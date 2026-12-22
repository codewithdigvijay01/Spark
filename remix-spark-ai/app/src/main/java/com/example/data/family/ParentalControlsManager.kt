package com.example.data.family

import android.content.Context
import com.example.R
import com.example.data.schedule.ScheduleNotificationHelper
import com.example.util.UiPrefs
import com.google.firebase.FirebaseApp
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.ListenerRegistration
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await
import org.json.JSONObject
import java.security.MessageDigest
import java.security.SecureRandom
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.util.Locale
import java.util.UUID

object ParentalControlsManager {

    private const val PREFS_NAME = "spark_parental_controls_cache"
    private const val INVITE_EXPIRY_MS = 7L * 24L * 60L * 60L * 1000L // 7 days
    private const val CODE_ALPHABET = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789"
    private const val CODE_LENGTH = 8

    const val WEB_SEARCH_RESTRICTED_MESSAGE =
        "Web Search is currently unavailable. Your parent or guardian has disabled this feature."
    const val IMAGE_GEN_RESTRICTED_MESSAGE =
        "Image Generation is currently unavailable. Your parent or guardian has disabled this feature."
    const val PLUGINS_RESTRICTED_MESSAGE =
        "Plugins are currently unavailable. Your parent or guardian has disabled this feature."
    const val PHONE_CONTROL_RESTRICTED_MESSAGE =
        "Phone Control is currently unavailable. Your parent or guardian has disabled this feature."
    const val VOICE_RESTRICTED_MESSAGE =
        "Voice is currently unavailable. Your parent or guardian has disabled this feature."

    private val EMAIL_REGEX = Regex(
        "^[A-Za-z0-9+_.-]+@[A-Za-z0-9.-]+\\.[A-Za-z]{2,24}$"
    )
    private val secureRandom = SecureRandom()
    private val managerScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private val _state = MutableStateFlow(FamilyOverviewState())
    val state: StateFlow<FamilyOverviewState> = _state.asStateFlow()

    @Volatile
    private var appContext: Context? = null

    @Volatile
    private var observedUid: String? = null

    private var outgoingInvitesReg: ListenerRegistration? = null
    private var incomingInvitesReg: ListenerRegistration? = null
    private var childLinksReg: ListenerRegistration? = null
    private var parentLinksReg: ListenerRegistration? = null
    private var selfRestrictionsReg: ListenerRegistration? = null
    private val childRestrictionsRegs = mutableMapOf<String, ListenerRegistration>()
    private val childUsageRegs = mutableMapOf<String, ListenerRegistration>()

    // =========================================================================
    // Pure Validation & Cryptographic Helpers (JVM-testable)
    // =========================================================================

    fun normalizeEmail(raw: String): String =
        raw.trim().lowercase(Locale.US)

    fun isValidEmail(raw: String): Boolean {
        val normalized = normalizeEmail(raw)
        return normalized.length in 5..254 && EMAIL_REGEX.matches(normalized)
    }

    fun normalizePhoneDigits(raw: String): String =
        raw.filter { it.isDigit() }

    fun isValidPhone(raw: String): Boolean {
        val digits = normalizePhoneDigits(raw)
        return digits.length in 7..15
    }

    /**
     * Computes a 64-character lowercase hex SHA-256 hash of normalized phone digits.
     * Raw phone numbers are NEVER stored in Firestore.
     */
    fun sha256PhoneHash(rawPhone: String): String {
        val digits = normalizePhoneDigits(rawPhone)
        require(digits.isNotEmpty()) { "Phone number must contain digits" }
        val digest = MessageDigest.getInstance("SHA-256")
            .digest(digits.toByteArray(Charsets.UTF_8))
        return digest.joinToString("") { "%02x".format(it) }
    }

    fun generateInviteCode(): String {
        val sb = StringBuilder(CODE_LENGTH)
        repeat(CODE_LENGTH) {
            sb.append(CODE_ALPHABET[secureRandom.nextInt(CODE_ALPHABET.length)])
        }
        return sb.toString()
    }

    data class ResolvedPair(
        val parentUid: String,
        val parentName: String,
        val parentEmail: String,
        val childUid: String,
        val childName: String,
        val childEmail: String
    ) {
        val linkId: String get() = "${parentUid}_${childUid}"
    }

    fun resolveParentAndChild(
        senderUid: String,
        senderName: String,
        senderEmail: String,
        recipientUid: String,
        recipientName: String,
        recipientEmail: String,
        relation: FamilyInviteRelation
    ): ResolvedPair {
        return when (relation) {
            FamilyInviteRelation.MY_PARENT_OR_GUARDIAN -> ResolvedPair(
                parentUid = recipientUid,
                parentName = recipientName.ifBlank { "Parent / Guardian" },
                parentEmail = recipientEmail,
                childUid = senderUid,
                childName = senderName.ifBlank { "Child" },
                childEmail = senderEmail
            )
            FamilyInviteRelation.MY_CHILD -> ResolvedPair(
                parentUid = senderUid,
                parentName = senderName.ifBlank { "Parent / Guardian" },
                parentEmail = senderEmail,
                childUid = recipientUid,
                childName = recipientName.ifBlank { "Child" },
                childEmail = recipientEmail
            )
        }
    }

    // =========================================================================
    // Initialization & Real-Time Firestore Listeners
    // =========================================================================

    fun initialize(context: Context) {
        val app = context.applicationContext
        appContext = app
        ensureSubscribedForCurrentUser(app)
    }

    fun ensureSubscribedForCurrentUser(context: Context) {
        val app = context.applicationContext
        appContext = app
        val user = try {
            if (FirebaseApp.getApps(app).isEmpty()) null else FirebaseAuth.getInstance().currentUser
        } catch (_: Exception) {
            null
        }

        if (user == null || user.isAnonymous) {
            detachAllListeners()
            observedUid = null
            _state.value = FamilyOverviewState()
            return
        }

        val uid = user.uid
        val email = user.email?.let { normalizeEmail(it) }.orEmpty()
        val displayName = user.displayName?.takeIf { it.isNotBlank() }
            ?: email.substringBefore('@').ifBlank { "Spark User" }

        // Load cached restrictions & daily usage immediately so offline enforcement is instantaneous
        val cachedLink = loadCachedParentLink(app, uid)
        val cachedRestrictions = loadCachedChildRestrictions(app, uid)
        val selfMinutes = getSelfUsedMinutesToday(app, uid)

        if (observedUid == uid && childLinksReg != null && parentLinksReg != null) {
            refreshAppGate(app)
            return
        }

        detachAllListeners()
        observedUid = uid

        val initialGate = computeGate(
            isSupervised = cachedLink != null,
            parentName = cachedRestrictions?.parentName ?: cachedLink?.parentName,
            restrictions = cachedRestrictions,
            usedMinutesToday = selfMinutes
        )

        _state.value = FamilyOverviewState(
            currentUid = uid,
            currentUserEmail = email,
            currentUserName = displayName,
            isSupervisedChild = cachedLink != null,
            activeParentLink = cachedLink,
            activeChildRestrictions = cachedRestrictions,
            usedMinutesTodaySelf = selfMinutes,
            appGateState = initialGate,
            isLoading = true
        )

        val db = getFirestore(app) ?: return

        // 1. Outgoing invites sent by current user
        outgoingInvitesReg = db.collection("familyInvites")
            .whereEqualTo("fromUid", uid)
            .addSnapshotListener { snap, err ->
                if (err != null || snap == null) return@addSnapshotListener
                val now = System.currentTimeMillis()
                val allOutgoing = snap.documents.mapNotNull { docToInvite(it) }
                allOutgoing.forEach { inv ->
                    checkAndNotifyInviteTransition(app, uid, inv)
                }
                val pendingOutgoing = allOutgoing
                    .filter { it.effectiveStatus(now) == FamilyInviteStatus.PENDING }
                    .sortedByDescending { it.createdAt }
                _state.value = _state.value.copy(
                    outgoingPendingInvites = pendingOutgoing,
                    isLoading = false,
                    lastSyncAtMs = now
                )
            }

        // 2. Incoming email invites addressed to current user's verified email
        if (email.isNotBlank()) {
            incomingInvitesReg = db.collection("familyInvites")
                .whereEqualTo("toEmail", email)
                .whereEqualTo("status", "pending")
                .addSnapshotListener { snap, err ->
                    if (err != null || snap == null) return@addSnapshotListener
                    val now = System.currentTimeMillis()
                    val pendingIncoming = snap.documents
                        .mapNotNull { docToInvite(it) }
                        .filter { it.fromUid != uid && !it.isExpired(now) }
                        .sortedByDescending { it.createdAt }

                    pendingIncoming.forEach { inv ->
                        notifyIncomingInviteOnce(app, uid, inv)
                    }

                    _state.value = _state.value.copy(
                        incomingPendingInvites = pendingIncoming,
                        isLoading = false,
                        lastSyncAtMs = now
                    )
                }
        }

        // 3. Links where current user is the supervised child
        childLinksReg = db.collection("families")
            .whereEqualTo("childUid", uid)
            .addSnapshotListener { snap, err ->
                if (err != null || snap == null) return@addSnapshotListener
                val links = snap.documents.mapNotNull { docToFamilyLink(it) }
                links.filter { !it.isActive }.forEach { unlinked ->
                    notifyUnlinkedOnce(app, uid, unlinked)
                }
                val activeParentLink = links
                    .filter { it.isActive }
                    .maxByOrNull { it.updatedAt }

                if (activeParentLink != null) {
                    saveCachedParentLink(app, uid, activeParentLink)
                    attachSelfRestrictionsListener(app, db, uid, activeParentLink)
                } else {
                    clearCachedChildState(app, uid)
                    selfRestrictionsReg?.remove()
                    selfRestrictionsReg = null
                    _state.value = _state.value.copy(
                        isSupervisedChild = false,
                        activeParentLink = null,
                        activeChildRestrictions = null,
                        appGateState = ParentalAppGateState.Allowed,
                        isLoading = false,
                        lastSyncAtMs = System.currentTimeMillis()
                    )
                }
            }

        // 4. Links where current user is the supervising parent
        parentLinksReg = db.collection("families")
            .whereEqualTo("parentUid", uid)
            .addSnapshotListener { snap, err ->
                if (err != null || snap == null) return@addSnapshotListener
                val allLinks = snap.documents.mapNotNull { docToFamilyLink(it) }
                allLinks.filter { !it.isActive }.forEach { unlinked ->
                    notifyUnlinkedOnce(app, uid, unlinked)
                }
                val activeChildren = allLinks
                    .filter { it.isActive }
                    .sortedByDescending { it.updatedAt }

                syncLinkedChildrenListeners(app, db, uid, activeChildren)
                _state.value = _state.value.copy(
                    linkedChildren = activeChildren,
                    isLoading = false,
                    lastSyncAtMs = System.currentTimeMillis()
                )
            }
    }

    private fun attachSelfRestrictionsListener(
        context: Context,
        db: FirebaseFirestore,
        childUid: String,
        parentLink: FamilyLinkItem
    ) {
        selfRestrictionsReg?.remove()
        selfRestrictionsReg = db.collection("parentalControls")
            .document(childUid)
            .addSnapshotListener { doc, err ->
                if (err != null) return@addSnapshotListener
                val parsed = if (doc != null && doc.exists()) {
                    docToRestrictions(doc)
                } else {
                    ParentalRestrictionConfig.defaultForChild(
                        childUid = childUid,
                        parentUid = parentLink.parentUid,
                        parentName = parentLink.parentName
                    )
                }
                if (parsed != null) {
                    saveCachedChildRestrictions(context, childUid, parsed)
                    if (doc != null && doc.exists()) {
                        notifyChildRulesUpdatedOnce(context, childUid, parsed)
                    }
                }
                val selfMinutes = getSelfUsedMinutesToday(context, childUid)
                val gate = computeGate(
                    isSupervised = true,
                    parentName = parsed?.parentName ?: parentLink.parentName,
                    restrictions = parsed,
                    usedMinutesToday = selfMinutes
                )
                _state.value = _state.value.copy(
                    isSupervisedChild = true,
                    activeParentLink = parentLink,
                    activeChildRestrictions = parsed,
                    usedMinutesTodaySelf = selfMinutes,
                    appGateState = gate,
                    lastSyncAtMs = System.currentTimeMillis()
                )
                // Also push initial usage summary so parent dashboard has today's usage right away
                managerScope.launch {
                    syncSelfUsageToFirestore(context, childUid, parentLink.parentUid)
                }
            }
    }

    private fun syncLinkedChildrenListeners(
        context: Context,
        db: FirebaseFirestore,
        parentUid: String,
        activeChildren: List<FamilyLinkItem>
    ) {
        val activeChildUids = activeChildren.map { it.childUid }.toSet()

        // Remove stale listeners
        val staleRules = childRestrictionsRegs.keys.filter { it !in activeChildUids }
        staleRules.forEach { childRestrictionsRegs.remove(it)?.remove() }
        val staleUsage = childUsageRegs.keys.filter { it !in activeChildUids }
        staleUsage.forEach { childUsageRegs.remove(it)?.remove() }

        activeChildren.forEach { link ->
            val childUid = link.childUid
            if (!childRestrictionsRegs.containsKey(childUid)) {
                childRestrictionsRegs[childUid] = db.collection("parentalControls")
                    .document(childUid)
                    .addSnapshotListener { doc, err ->
                        if (err != null) return@addSnapshotListener
                        val config = if (doc != null && doc.exists()) {
                            docToRestrictions(doc)
                        } else {
                            // Parent automatically initializes default parentalControls doc if missing
                            val defaultCfg = ParentalRestrictionConfig.defaultForChild(
                                childUid = childUid,
                                parentUid = parentUid,
                                parentName = link.parentName
                            )
                            managerScope.launch {
                                runCatching {
                                    db.collection("parentalControls")
                                        .document(childUid)
                                        .set(restrictionsToMap(defaultCfg))
                                        .await()
                                }
                            }
                            defaultCfg
                        }
                        if (config != null) {
                            val updatedMap = _state.value.childRestrictionsByUid.toMutableMap()
                            updatedMap[childUid] = config
                            _state.value = _state.value.copy(
                                childRestrictionsByUid = updatedMap,
                                lastSyncAtMs = System.currentTimeMillis()
                            )
                        }
                    }
            }

            if (!childUsageRegs.containsKey(childUid)) {
                childUsageRegs[childUid] = db.collection("familyUsage")
                    .document(childUid)
                    .addSnapshotListener { doc, err ->
                        if (err != null) return@addSnapshotListener
                        val summary = if (doc != null && doc.exists()) {
                            docToUsageSummary(doc)
                        } else {
                            ChildDailyUsageSummary(
                                childUid = childUid,
                                parentUid = parentUid
                            )
                        }
                        if (summary != null) {
                            val updatedMap = _state.value.childUsageByUid.toMutableMap()
                            updatedMap[childUid] = summary
                            _state.value = _state.value.copy(
                                childUsageByUid = updatedMap,
                                lastSyncAtMs = System.currentTimeMillis()
                            )
                        }
                    }
            }
        }
    }

    private fun detachAllListeners() {
        outgoingInvitesReg?.remove()
        outgoingInvitesReg = null
        incomingInvitesReg?.remove()
        incomingInvitesReg = null
        childLinksReg?.remove()
        childLinksReg = null
        parentLinksReg?.remove()
        parentLinksReg = null
        selfRestrictionsReg?.remove()
        selfRestrictionsReg = null
        childRestrictionsRegs.values.forEach { it.remove() }
        childRestrictionsRegs.clear()
        childUsageRegs.values.forEach { it.remove() }
        childUsageRegs.clear()
    }

    // =========================================================================
    // Real Firestore Actions: Send, Accept, Decline, Cancel, Update, Unlink
    // =========================================================================

    suspend fun sendInvite(
        context: Context,
        method: InviteMethod,
        rawInput: String,
        relation: FamilyInviteRelation
    ): Result<FamilyInviteItem> {
        val app = context.applicationContext
        val user = try {
            FirebaseAuth.getInstance().currentUser
        } catch (_: Exception) {
            null
        }
        if (user == null || user.isAnonymous) {
            return Result.failure(IllegalStateException("Sign in with Google to invite a family member."))
        }

        val db = getFirestore(app)
            ?: return Result.failure(IllegalStateException("Cloud database is unavailable."))

        val senderUid = user.uid
        val senderEmail = user.email?.let { normalizeEmail(it) }.orEmpty()
        val senderName = user.displayName?.takeIf { it.isNotBlank() }
            ?: senderEmail.substringBefore('@').ifBlank { "Spark User" }

        // If sender is already a supervised child and tries to add another parent, prevent conflict
        if (relation == FamilyInviteRelation.MY_PARENT_OR_GUARDIAN && _state.value.isSupervisedChild) {
            return Result.failure(
                IllegalStateException("Your account is already linked to a parent or guardian.")
            )
        }

        val targetEmail: String
        val targetPhoneHash: String

        when (method) {
            InviteMethod.EMAIL -> {
                if (!isValidEmail(rawInput)) {
                    return Result.failure(IllegalArgumentException("Enter a valid email address."))
                }
                targetEmail = normalizeEmail(rawInput)
                if (senderEmail.isNotBlank() && targetEmail == senderEmail) {
                    return Result.failure(IllegalArgumentException("You cannot send a family invitation to your own email."))
                }
                targetPhoneHash = ""
            }
            InviteMethod.PHONE -> {
                if (!isValidPhone(rawInput)) {
                    return Result.failure(IllegalArgumentException("Enter a valid phone number (7–15 digits)."))
                }
                targetEmail = ""
                targetPhoneHash = sha256PhoneHash(rawInput)
            }
        }

        return try {
            val now = System.currentTimeMillis()
            // Check for duplicate active pending invites from this user
            val existingSnap = db.collection("familyInvites")
                .whereEqualTo("fromUid", senderUid)
                .whereEqualTo("status", "pending")
                .get()
                .await()

            val duplicate = existingSnap.documents
                .mapNotNull { docToInvite(it) }
                .firstOrNull { inv ->
                    !inv.isExpired(now) && (
                        (method == InviteMethod.EMAIL && inv.toEmail == targetEmail) ||
                            (method == InviteMethod.PHONE && inv.phoneHash == targetPhoneHash)
                        )
                }

            if (duplicate != null) {
                return Result.failure(
                    IllegalStateException("An active invitation is already pending for this family member (Code: ${duplicate.code}).")
                )
            }

            val inviteId = "inv_${UUID.randomUUID().toString().replace("-", "").take(16)}"
            val code = generateInviteCode()
            val expiresAt = now + INVITE_EXPIRY_MS

            val item = FamilyInviteItem(
                inviteId = inviteId,
                fromUid = senderUid,
                fromName = senderName,
                fromEmail = senderEmail,
                inviteMethod = method,
                toEmail = targetEmail,
                phoneHash = targetPhoneHash,
                relation = relation,
                status = FamilyInviteStatus.PENDING,
                code = code,
                createdAt = now,
                expiresAt = expiresAt,
                updatedAt = now
            )

            val payload = mutableMapOf<String, Any>(
                "inviteId" to item.inviteId,
                "fromUid" to item.fromUid,
                "fromName" to item.fromName,
                "inviteMethod" to item.inviteMethod.firestoreKey,
                "relation" to item.relation.firestoreKey,
                "status" to item.status.firestoreKey,
                "code" to item.code,
                "createdAt" to item.createdAt,
                "expiresAt" to item.expiresAt,
                "updatedAt" to item.updatedAt
            )
            if (item.fromEmail.isNotBlank()) {
                payload["fromEmail"] = item.fromEmail
            }
            if (method == InviteMethod.EMAIL) {
                payload["toEmail"] = item.toEmail
            } else {
                payload["phoneHash"] = item.phoneHash
            }

            db.collection("familyInvites")
                .document(inviteId)
                .set(payload)
                .await()

            Result.success(item)
        } catch (e: Exception) {
            Result.failure(
                IllegalStateException(
                    e.localizedMessage?.takeIf { it.isNotBlank() }
                        ?: "Could not send invitation. Check your connection and try again."
                )
            )
        }
    }

    /**
     * Looks up a pending invitation by its 8-character code and accepts it, or accepts a known
     * [inviteId] directly.
     */
    suspend fun acceptInviteByCode(
        context: Context,
        rawCode: String
    ): Result<FamilyLinkItem> {
        val app = context.applicationContext
        val cleanCode = rawCode.trim().uppercase(Locale.US)
        if (cleanCode.length != CODE_LENGTH) {
            return Result.failure(IllegalArgumentException("Enter a valid 8-character invitation code."))
        }
        val db = getFirestore(app)
            ?: return Result.failure(IllegalStateException("Cloud database is unavailable."))

        return try {
            val snap = db.collection("familyInvites")
                .whereEqualTo("code", cleanCode)
                .whereEqualTo("status", "pending")
                .get()
                .await()

            val inviteDoc = snap.documents.firstOrNull()
                ?: return Result.failure(IllegalArgumentException("No active pending invitation found for code $cleanCode."))
            val invite = docToInvite(inviteDoc)
                ?: return Result.failure(IllegalArgumentException("Invitation could not be read."))

            acceptInviteItem(app, invite)
        } catch (e: Exception) {
            Result.failure(
                IllegalStateException(
                    e.localizedMessage?.takeIf { it.isNotBlank() }
                        ?: "Could not verify invitation code."
                )
            )
        }
    }

    suspend fun acceptInviteItem(
        context: Context,
        invite: FamilyInviteItem
    ): Result<FamilyLinkItem> {
        val app = context.applicationContext
        val user = try {
            FirebaseAuth.getInstance().currentUser
        } catch (_: Exception) {
            null
        }
        if (user == null || user.isAnonymous) {
            return Result.failure(IllegalStateException("Sign in with Google to accept a family invitation."))
        }

        val recipientUid = user.uid
        val recipientEmail = user.email?.let { normalizeEmail(it) }.orEmpty()
        val recipientName = user.displayName?.takeIf { it.isNotBlank() }
            ?: recipientEmail.substringBefore('@').ifBlank { "Family Member" }

        if (invite.fromUid == recipientUid) {
            return Result.failure(IllegalArgumentException("You cannot accept your own invitation."))
        }

        val now = System.currentTimeMillis()
        if (invite.isExpired(now)) {
            return Result.failure(IllegalStateException("This invitation has expired."))
        }
        if (invite.status != FamilyInviteStatus.PENDING) {
            return Result.failure(IllegalStateException("This invitation is no longer pending."))
        }

        // If invite was sent by email, verify email matches (unless accepted via explicit 8-char code by another signed-in family Google account)
        val resolved = resolveParentAndChild(
            senderUid = invite.fromUid,
            senderName = invite.fromName,
            senderEmail = invite.fromEmail,
            recipientUid = recipientUid,
            recipientName = recipientName,
            recipientEmail = recipientEmail,
            relation = invite.relation
        )

        val db = getFirestore(app)
            ?: return Result.failure(IllegalStateException("Cloud database is unavailable."))

        return try {
            val linkItem = FamilyLinkItem(
                linkId = resolved.linkId,
                parentUid = resolved.parentUid,
                parentName = resolved.parentName,
                parentEmail = resolved.parentEmail,
                childUid = resolved.childUid,
                childName = resolved.childName,
                childEmail = resolved.childEmail,
                status = "active",
                inviteId = invite.inviteId,
                createdAt = now,
                updatedAt = now
            )

            // 1. Update invite status to accepted
            val inviteRef = db.collection("familyInvites").document(invite.inviteId)
            val linkRef = db.collection("families").document(resolved.linkId)

            db.runBatch { batch ->
                batch.update(
                    inviteRef,
                    mapOf(
                        "status" to FamilyInviteStatus.ACCEPTED.firestoreKey,
                        "acceptedByUid" to recipientUid,
                        "acceptedByName" to recipientName,
                        "updatedAt" to now
                    )
                )
                batch.set(linkRef, familyLinkToMap(linkItem))
            }.await()

            // 2. If the accepting user is the parent, initialize default parentalControls/{childUid}
            if (recipientUid == resolved.parentUid) {
                val defaultControls = ParentalRestrictionConfig.defaultForChild(
                    childUid = resolved.childUid,
                    parentUid = resolved.parentUid,
                    parentName = resolved.parentName,
                    nowMs = now
                )
                runCatching {
                    db.collection("parentalControls")
                        .document(resolved.childUid)
                        .set(restrictionsToMap(defaultControls))
                        .await()
                }
            }

            Result.success(linkItem)
        } catch (e: Exception) {
            Result.failure(
                IllegalStateException(
                    e.localizedMessage?.takeIf { it.isNotBlank() }
                        ?: "Could not complete family link."
                )
            )
        }
    }

    suspend fun declineInvite(
        context: Context,
        invite: FamilyInviteItem
    ): Result<Unit> {
        val app = context.applicationContext
        val user = try {
            FirebaseAuth.getInstance().currentUser
        } catch (_: Exception) {
            null
        } ?: return Result.failure(IllegalStateException("Sign in required."))

        val db = getFirestore(app)
            ?: return Result.failure(IllegalStateException("Cloud database is unavailable."))
        val now = System.currentTimeMillis()

        return try {
            db.collection("familyInvites")
                .document(invite.inviteId)
                .update(
                    mapOf(
                        "status" to FamilyInviteStatus.DECLINED.firestoreKey,
                        "acceptedByUid" to user.uid,
                        "updatedAt" to now
                    )
                )
                .await()
            Result.success(Unit)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun cancelOutgoingInvite(
        context: Context,
        invite: FamilyInviteItem
    ): Result<Unit> {
        val app = context.applicationContext
        val db = getFirestore(app)
            ?: return Result.failure(IllegalStateException("Cloud database is unavailable."))
        val now = System.currentTimeMillis()
        return try {
            db.collection("familyInvites")
                .document(invite.inviteId)
                .update(
                    mapOf(
                        "status" to FamilyInviteStatus.CANCELLED.firestoreKey,
                        "updatedAt" to now
                    )
                )
                .await()
            Result.success(Unit)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    /**
     * Parent-only update of a linked child's supervision settings at `/parentalControls/{childUid}`.
     */
    suspend fun updateChildRestrictions(
        context: Context,
        updated: ParentalRestrictionConfig
    ): Result<ParentalRestrictionConfig> {
        val app = context.applicationContext
        val user = try {
            FirebaseAuth.getInstance().currentUser
        } catch (_: Exception) {
            null
        }
        if (user == null || user.uid != updated.parentUid) {
            return Result.failure(IllegalStateException("Only the linked parent or guardian can update supervision settings."))
        }

        val db = getFirestore(app)
            ?: return Result.failure(IllegalStateException("Cloud database is unavailable."))

        val stamped = updated.copy(updatedAt = System.currentTimeMillis())
        return try {
            db.collection("parentalControls")
                .document(stamped.childUid)
                .set(restrictionsToMap(stamped))
                .await()

            val nextMap = _state.value.childRestrictionsByUid.toMutableMap()
            nextMap[stamped.childUid] = stamped
            _state.value = _state.value.copy(
                childRestrictionsByUid = nextMap,
                lastSyncAtMs = stamped.updatedAt
            )
            Result.success(stamped)
        } catch (e: Exception) {
            Result.failure(
                IllegalStateException(
                    e.localizedMessage?.takeIf { it.isNotBlank() }
                        ?: "Could not save parental control settings."
                )
            )
        }
    }

    /**
     * Unlinks an active family relationship cleanly in Firestore.
     */
    suspend fun unlinkFamilyMember(
        context: Context,
        link: FamilyLinkItem
    ): Result<Unit> {
        val app = context.applicationContext
        val user = try {
            FirebaseAuth.getInstance().currentUser
        } catch (_: Exception) {
            null
        } ?: return Result.failure(IllegalStateException("Sign in required."))

        val db = getFirestore(app)
            ?: return Result.failure(IllegalStateException("Cloud database is unavailable."))
        val now = System.currentTimeMillis()

        return try {
            db.collection("families")
                .document(link.linkId)
                .update(
                    mapOf(
                        "status" to "unlinked",
                        "unlinkedByUid" to user.uid,
                        "updatedAt" to now
                    )
                )
                .await()

            if (user.uid == link.childUid) {
                clearCachedChildState(app, user.uid)
                _state.value = _state.value.copy(
                    isSupervisedChild = false,
                    activeParentLink = null,
                    activeChildRestrictions = null,
                    appGateState = ParentalAppGateState.Allowed,
                    lastSyncAtMs = now
                )
            }
            Result.success(Unit)
        } catch (e: Exception) {
            Result.failure(
                IllegalStateException(
                    e.localizedMessage?.takeIf { it.isNotBlank() }
                        ?: "Could not unlink family member."
                )
            )
        }
    }

    // =========================================================================
    // Real-Time Feature Enforcement & Usage Minute Tracking
    // =========================================================================

    fun activeChildRestrictions(context: Context? = appContext): ParentalRestrictionConfig? {
        val current = _state.value
        if (current.isSupervisedChild && current.activeChildRestrictions != null) {
            return current.activeChildRestrictions
        }
        val ctx = context?.applicationContext ?: appContext ?: return null
        val uid = try {
            if (FirebaseApp.getApps(ctx).isEmpty()) null else FirebaseAuth.getInstance().currentUser?.uid
        } catch (_: Exception) {
            null
        } ?: return null
        val cachedLink = loadCachedParentLink(ctx, uid) ?: return null
        return loadCachedChildRestrictions(ctx, uid) ?: ParentalRestrictionConfig.defaultForChild(
            childUid = uid,
            parentUid = cachedLink.parentUid,
            parentName = cachedLink.parentName
        )
    }

    fun isWebSearchAllowed(context: Context? = appContext): Boolean =
        activeChildRestrictions(context)?.webSearchAllowed ?: true

    fun isImageGenerationAllowed(context: Context? = appContext): Boolean =
        activeChildRestrictions(context)?.imageGenAllowed ?: true

    fun isPluginsAllowed(context: Context? = appContext): Boolean =
        activeChildRestrictions(context)?.pluginsAllowed ?: true

    fun isPhoneControlAllowed(context: Context? = appContext): Boolean =
        activeChildRestrictions(context)?.phoneControlAllowed ?: true

    fun isVoiceAllowed(context: Context? = appContext): Boolean =
        activeChildRestrictions(context)?.voiceAllowed ?: true

    fun isStrictContentSafetyActive(context: Context? = appContext): Boolean {
        val childRules = activeChildRestrictions(context)
        if (childRules != null) {
            return childRules.contentSafetyMode == ContentSafetyLevel.STRICT
        }
        // Also respect self-managed local parental safe mode toggle if enabled
        val prefs = UiPrefs.stateFlow.value
        return prefs.parentalControlsEnabled && prefs.parentalSafeMode
    }

    fun refreshAppGate(context: Context? = appContext): ParentalAppGateState {
        val ctx = context?.applicationContext ?: appContext
        val current = _state.value
        val uid = current.currentUid
        val selfMinutes = if (ctx != null && uid != null) {
            getSelfUsedMinutesToday(ctx, uid)
        } else {
            current.usedMinutesTodaySelf
        }
        val gate = computeGate(
            isSupervised = current.isSupervisedChild,
            parentName = current.managedByParentName,
            restrictions = current.activeChildRestrictions,
            usedMinutesToday = selfMinutes
        )
        if (current.appGateState != gate || current.usedMinutesTodaySelf != selfMinutes) {
            _state.value = current.copy(
                usedMinutesTodaySelf = selfMinutes,
                appGateState = gate
            )
        }
        return gate
    }

    fun computeGate(
        isSupervised: Boolean,
        parentName: String?,
        restrictions: ParentalRestrictionConfig?,
        usedMinutesToday: Int,
        nowInstant: Instant = Instant.now()
    ): ParentalAppGateState {
        if (!isSupervised || restrictions == null) return ParentalAppGateState.Allowed
        val resolvedParent = parentName?.takeIf { it.isNotBlank() }
            ?: restrictions.parentName.ifBlank { "Parent / Guardian" }

        if (restrictions.isCurrentlyInQuietHours(nowInstant)) {
            return ParentalAppGateState.QuietHoursActive(
                parentName = resolvedParent,
                endTimeFormatted = restrictions.formattedEndTime(),
                quietRangeFormatted = restrictions.formattedQuietHoursRange()
            )
        }
        if (restrictions.dailyLimitEnabled && usedMinutesToday >= restrictions.dailyLimitMinutes) {
            return ParentalAppGateState.DailyLimitReached(
                parentName = resolvedParent,
                dailyLimitMinutes = restrictions.dailyLimitMinutes,
                usedMinutesToday = usedMinutesToday
            )
        }
        return ParentalAppGateState.Allowed
    }

    /**
     * Called once per active foreground minute in MainScreen.
     * Increments today's usage minutes, refreshes the Daily Time Limit gate, and syncs
     * privacy-preserving daily minutes to `/familyUsage/{childUid}` if supervised.
     */
    fun recordActiveForegroundMinute(context: Context) {
        val app = context.applicationContext
        appContext = app
        val uid = _state.value.currentUid ?: run {
            try {
                FirebaseAuth.getInstance().currentUser?.uid
            } catch (_: Exception) {
                null
            }
        } ?: return

        val prefs = app.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val today = LocalDate.now()
        val todayEpoch = today.toEpochDay()
        val todayLabel = today.toString()

        val dayKey = "usage_day_epoch_$uid"
        val minKey = "usage_minutes_today_$uid"
        val weekKey = "usage_weekly_json_$uid"

        val storedEpoch = prefs.getLong(dayKey, -1L)
        val currentMinutes = if (storedEpoch == todayEpoch) {
            prefs.getInt(minKey, 0)
        } else {
            0
        }
        val nextMinutes = (currentMinutes + 1).coerceAtMost(1440)

        val weeklyMap = parseWeeklyMinutesJson(prefs.getString(weekKey, "{}").orEmpty()).toMutableMap()
        weeklyMap[todayLabel] = nextMinutes
        // Keep only last 7 days
        val cutoffLabel = today.minusDays(6).toString()
        val trimmedWeekly = weeklyMap.filterKeys { it >= cutoffLabel }

        prefs.edit()
            .putLong(dayKey, todayEpoch)
            .putInt(minKey, nextMinutes)
            .putString(weekKey, encodeWeeklyMinutesJson(trimmedWeekly))
            .apply()

        refreshAppGate(app)

        val activeRestrictions = _state.value.activeChildRestrictions
        if (_state.value.isSupervisedChild &&
            activeRestrictions != null &&
            activeRestrictions.dailyLimitEnabled &&
            activeRestrictions.dailyLimitMinutes > 5 &&
            nextMinutes == activeRestrictions.dailyLimitMinutes - 5
        ) {
            com.example.data.notifications.SparkNotificationCenter.dispatch(
                context = app,
                category = com.example.data.notifications.SparkNotificationCategory.USAGE,
                eventKey = "parental_5min_warning_${todayLabel}_$uid",
                title = "5 minutes left today",
                body = "You have 5 minutes remaining in today's Spark AI screen time limit.",
                deepLinkUri = "spark://family/controls",
                extraActionLabel = "View limits"
            )
        } else {
            val breakMinutes = com.example.util.UiPrefs.stateFlow.value.breakReminderInterval.minutes
            if (breakMinutes > 0 && nextMinutes > 0 && nextMinutes % breakMinutes == 0) {
                com.example.data.notifications.SparkNotificationCenter.dispatch(
                    context = app,
                    category = com.example.data.notifications.SparkNotificationCategory.USAGE,
                    eventKey = "usage_break_${todayLabel}_$nextMinutes",
                    title = "Time for a quick break",
                    body = "You've been using Spark AI for $nextMinutes minutes continuously. Rest your eyes for a moment.",
                    deepLinkUri = "spark://family/controls"
                )
            }
        }

        val parentUid = _state.value.activeParentLink?.parentUid
            ?: _state.value.activeChildRestrictions?.parentUid
        if (_state.value.isSupervisedChild && !parentUid.isNullOrBlank()) {
            managerScope.launch {
                syncSelfUsageToFirestore(app, uid, parentUid)
            }
        }
    }

    fun getSelfUsedMinutesToday(context: Context, uid: String): Int {
        val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val todayEpoch = LocalDate.now().toEpochDay()
        val storedEpoch = prefs.getLong("usage_day_epoch_$uid", -1L)
        return if (storedEpoch == todayEpoch) {
            prefs.getInt("usage_minutes_today_$uid", 0).coerceIn(0, 1440)
        } else {
            0
        }
    }

    private suspend fun syncSelfUsageToFirestore(
        context: Context,
        childUid: String,
        parentUid: String
    ) {
        val db = getFirestore(context) ?: return
        val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val today = LocalDate.now()
        val todayEpoch = today.toEpochDay()
        val todayLabel = today.toString()
        val minutesToday = getSelfUsedMinutesToday(context, childUid)
        val weeklyMap = parseWeeklyMinutesJson(prefs.getString("usage_weekly_json_$childUid", "{}").orEmpty())
            .toMutableMap()
        weeklyMap[todayLabel] = minutesToday
        val cutoffLabel = today.minusDays(6).toString()
        val trimmedWeeklyJson = encodeWeeklyMinutesJson(weeklyMap.filterKeys { it >= cutoffLabel })

        val payload = mapOf(
            "childUid" to childUid,
            "parentUid" to parentUid,
            "dayEpoch" to todayEpoch,
            "dateLabel" to todayLabel,
            "usedMinutesToday" to minutesToday,
            "weeklyMinutesJson" to trimmedWeeklyJson,
            "updatedAt" to System.currentTimeMillis()
        )
        runCatching {
            db.collection("familyUsage")
                .document(childUid)
                .set(payload)
                .await()
        }
    }

    // =========================================================================
    // Notification Deduplication Helpers
    // =========================================================================

    private fun notifyIncomingInviteOnce(context: Context, uid: String, invite: FamilyInviteItem) {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val key = "notified_in_inv_${uid}_${invite.inviteId}"
        if (prefs.getBoolean(key, false)) return
        prefs.edit().putBoolean(key, true).apply()

        val roleText = if (invite.relation == FamilyInviteRelation.MY_PARENT_OR_GUARDIAN) {
            "invited you to supervise their Spark account as a parent or guardian."
        } else {
            "invited you to join their Spark family group."
        }
        ScheduleNotificationHelper.notifyFamilyEvent(
            context = context,
            eventKey = invite.inviteId,
            title = "New family invitation from ${invite.fromName}",
            body = "${invite.fromName} $roleText",
            actionLabel = "Review Invite"
        )
    }

    private fun checkAndNotifyInviteTransition(context: Context, uid: String, invite: FamilyInviteItem) {
        if (invite.status != FamilyInviteStatus.ACCEPTED && invite.status != FamilyInviteStatus.DECLINED) return
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val seenKey = "notified_out_inv_${uid}_${invite.inviteId}_${invite.status.firestoreKey}"
        if (prefs.getBoolean(seenKey, false)) return
        // Only notify if updated within the last 24 hours so old historical invites don't re-alert on fresh install
        if (System.currentTimeMillis() - invite.updatedAt > 24L * 60L * 60L * 1000L) {
            prefs.edit().putBoolean(seenKey, true).apply()
            return
        }
        prefs.edit().putBoolean(seenKey, true).apply()

        val who = invite.acceptedByName.ifBlank { invite.toEmail.ifBlank { "Your family member" } }
        if (invite.status == FamilyInviteStatus.ACCEPTED) {
            ScheduleNotificationHelper.notifyFamilyEvent(
                context = context,
                eventKey = "${invite.inviteId}_accepted",
                title = "Family invitation accepted",
                body = "$who accepted your Spark family invitation."
            )
        } else {
            ScheduleNotificationHelper.notifyFamilyEvent(
                context = context,
                eventKey = "${invite.inviteId}_declined",
                title = "Family invitation declined",
                body = "$who declined your Spark family invitation."
            )
        }
    }

    private fun notifyUnlinkedOnce(context: Context, uid: String, link: FamilyLinkItem) {
        if (link.unlinkedByUid.isBlank() || link.unlinkedByUid == uid) return
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val key = "notified_unlink_${uid}_${link.linkId}_${link.updatedAt}"
        if (prefs.getBoolean(key, false)) return
        if (System.currentTimeMillis() - link.updatedAt > 24L * 60L * 60L * 1000L) {
            prefs.edit().putBoolean(key, true).apply()
            return
        }
        prefs.edit().putBoolean(key, true).apply()

        val otherName = link.otherMemberName(uid)
        ScheduleNotificationHelper.notifyFamilyEvent(
            context = context,
            eventKey = "${link.linkId}_unlinked",
            title = "Family account unlinked",
            body = "$otherName unlinked from your Spark family group."
        )
    }

    private fun notifyChildRulesUpdatedOnce(
        context: Context,
        childUid: String,
        config: ParentalRestrictionConfig
    ) {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val lastSeenAt = prefs.getLong("last_notified_rules_ts_$childUid", 0L)
        if (lastSeenAt == 0L) {
            // Baseline first snapshot without firing a notification
            prefs.edit().putLong("last_notified_rules_ts_$childUid", config.updatedAt).apply()
            return
        }
        if (config.updatedAt <= lastSeenAt) return
        prefs.edit().putLong("last_notified_rules_ts_$childUid", config.updatedAt).apply()

        ScheduleNotificationHelper.notifyFamilyEvent(
            context = context,
            eventKey = "rules_${childUid}_${config.updatedAt}",
            title = "Parental controls updated",
            body = "${config.parentName} updated your Spark supervision settings."
        )
    }

    // =========================================================================
    // Local Offline Cache & Firestore Serialization
    // =========================================================================

    private fun saveCachedParentLink(context: Context, uid: String, link: FamilyLinkItem) {
        val json = JSONObject().apply {
            put("linkId", link.linkId)
            put("parentUid", link.parentUid)
            put("parentName", link.parentName)
            put("parentEmail", link.parentEmail)
            put("childUid", link.childUid)
            put("childName", link.childName)
            put("childEmail", link.childEmail)
            put("status", link.status)
            put("inviteId", link.inviteId)
            put("createdAt", link.createdAt)
            put("updatedAt", link.updatedAt)
        }
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putString("cached_parent_link_$uid", json.toString())
            .apply()
    }

    private fun loadCachedParentLink(context: Context, uid: String): FamilyLinkItem? {
        val raw = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getString("cached_parent_link_$uid", null) ?: return null
        return runCatching {
            val obj = JSONObject(raw)
            FamilyLinkItem(
                linkId = obj.optString("linkId"),
                parentUid = obj.optString("parentUid"),
                parentName = obj.optString("parentName"),
                parentEmail = obj.optString("parentEmail"),
                childUid = obj.optString("childUid"),
                childName = obj.optString("childName"),
                childEmail = obj.optString("childEmail"),
                status = obj.optString("status", "active"),
                inviteId = obj.optString("inviteId"),
                createdAt = obj.optLong("createdAt"),
                updatedAt = obj.optLong("updatedAt")
            ).takeIf { it.isActive && it.parentUid.isNotBlank() }
        }.getOrNull()
    }

    private fun saveCachedChildRestrictions(
        context: Context,
        uid: String,
        config: ParentalRestrictionConfig
    ) {
        val json = JSONObject().apply {
            put("childUid", config.childUid)
            put("parentUid", config.parentUid)
            put("parentName", config.parentName)
            put("dailyLimitEnabled", config.dailyLimitEnabled)
            put("dailyLimitMinutes", config.dailyLimitMinutes)
            put("quietHoursEnabled", config.quietHoursEnabled)
            put("quietStartMinuteOfDay", config.quietStartMinuteOfDay)
            put("quietEndMinuteOfDay", config.quietEndMinuteOfDay)
            put("quietDaysMask", config.quietDaysMask)
            put("timezoneId", config.timezoneId)
            put("imageGenAllowed", config.imageGenAllowed)
            put("webSearchAllowed", config.webSearchAllowed)
            put("pluginsAllowed", config.pluginsAllowed)
            put("phoneControlAllowed", config.phoneControlAllowed)
            put("voiceAllowed", config.voiceAllowed)
            put("contentSafetyMode", config.contentSafetyMode.firestoreKey)
            put("updatedAt", config.updatedAt)
        }
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putString("cached_child_rules_$uid", json.toString())
            .apply()
    }

    private fun loadCachedChildRestrictions(
        context: Context,
        uid: String
    ): ParentalRestrictionConfig? {
        val raw = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getString("cached_child_rules_$uid", null) ?: return null
        return runCatching {
            val obj = JSONObject(raw)
            ParentalRestrictionConfig(
                childUid = obj.optString("childUid", uid),
                parentUid = obj.optString("parentUid"),
                parentName = obj.optString("parentName", "Parent / Guardian"),
                dailyLimitEnabled = obj.optBoolean("dailyLimitEnabled", false),
                dailyLimitMinutes = obj.optInt("dailyLimitMinutes", 90).coerceIn(5, 1440),
                quietHoursEnabled = obj.optBoolean("quietHoursEnabled", false),
                quietStartMinuteOfDay = obj.optInt("quietStartMinuteOfDay", 21 * 60).coerceIn(0, 1439),
                quietEndMinuteOfDay = obj.optInt("quietEndMinuteOfDay", 7 * 60).coerceIn(0, 1439),
                quietDaysMask = obj.optInt("quietDaysMask", ParentalRestrictionConfig.ALL_DAYS_MASK).coerceIn(0, 127),
                timezoneId = obj.optString("timezoneId", ZoneId.systemDefault().id),
                imageGenAllowed = obj.optBoolean("imageGenAllowed", true),
                webSearchAllowed = obj.optBoolean("webSearchAllowed", true),
                pluginsAllowed = obj.optBoolean("pluginsAllowed", true),
                phoneControlAllowed = obj.optBoolean("phoneControlAllowed", true),
                voiceAllowed = obj.optBoolean("voiceAllowed", true),
                contentSafetyMode = ContentSafetyLevel.fromKey(obj.optString("contentSafetyMode", "strict")),
                updatedAt = obj.optLong("updatedAt", System.currentTimeMillis())
            )
        }.getOrNull()
    }

    private fun clearCachedChildState(context: Context, uid: String) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .remove("cached_parent_link_$uid")
            .remove("cached_child_rules_$uid")
            .apply()
    }

    private fun docToInvite(doc: DocumentSnapshot): FamilyInviteItem? {
        val id = doc.getString("inviteId") ?: doc.id
        val fromUid = doc.getString("fromUid") ?: return null
        val fromName = doc.getString("fromName") ?: "Spark User"
        return FamilyInviteItem(
            inviteId = id,
            fromUid = fromUid,
            fromName = fromName,
            fromEmail = doc.getString("fromEmail").orEmpty(),
            inviteMethod = InviteMethod.fromKey(doc.getString("inviteMethod")),
            toEmail = doc.getString("toEmail").orEmpty(),
            phoneHash = doc.getString("phoneHash").orEmpty(),
            relation = FamilyInviteRelation.fromKey(doc.getString("relation")),
            status = FamilyInviteStatus.fromKey(doc.getString("status")),
            code = doc.getString("code").orEmpty(),
            acceptedByUid = doc.getString("acceptedByUid").orEmpty(),
            acceptedByName = doc.getString("acceptedByName").orEmpty(),
            createdAt = doc.getLong("createdAt") ?: 0L,
            expiresAt = doc.getLong("expiresAt") ?: 0L,
            updatedAt = doc.getLong("updatedAt") ?: 0L
        )
    }

    private fun docToFamilyLink(doc: DocumentSnapshot): FamilyLinkItem? {
        val linkId = doc.getString("linkId") ?: doc.id
        val parentUid = doc.getString("parentUid") ?: return null
        val childUid = doc.getString("childUid") ?: return null
        return FamilyLinkItem(
            linkId = linkId,
            parentUid = parentUid,
            parentName = doc.getString("parentName") ?: "Parent / Guardian",
            parentEmail = doc.getString("parentEmail").orEmpty(),
            childUid = childUid,
            childName = doc.getString("childName") ?: "Child",
            childEmail = doc.getString("childEmail").orEmpty(),
            status = doc.getString("status") ?: "active",
            inviteId = doc.getString("inviteId").orEmpty(),
            unlinkedByUid = doc.getString("unlinkedByUid").orEmpty(),
            createdAt = doc.getLong("createdAt") ?: 0L,
            updatedAt = doc.getLong("updatedAt") ?: 0L
        )
    }

    private fun docToRestrictions(doc: DocumentSnapshot): ParentalRestrictionConfig? {
        val childUid = doc.getString("childUid") ?: doc.id
        val parentUid = doc.getString("parentUid") ?: return null
        return ParentalRestrictionConfig(
            childUid = childUid,
            parentUid = parentUid,
            parentName = doc.getString("parentName") ?: "Parent / Guardian",
            dailyLimitEnabled = doc.getBoolean("dailyLimitEnabled") ?: false,
            dailyLimitMinutes = (doc.getLong("dailyLimitMinutes")?.toInt() ?: 90).coerceIn(5, 1440),
            quietHoursEnabled = doc.getBoolean("quietHoursEnabled") ?: false,
            quietStartMinuteOfDay = (doc.getLong("quietStartMinuteOfDay")?.toInt() ?: (21 * 60)).coerceIn(0, 1439),
            quietEndMinuteOfDay = (doc.getLong("quietEndMinuteOfDay")?.toInt() ?: (7 * 60)).coerceIn(0, 1439),
            quietDaysMask = (doc.getLong("quietDaysMask")?.toInt() ?: ParentalRestrictionConfig.ALL_DAYS_MASK).coerceIn(0, 127),
            timezoneId = doc.getString("timezoneId") ?: ZoneId.systemDefault().id,
            imageGenAllowed = doc.getBoolean("imageGenAllowed") ?: true,
            webSearchAllowed = doc.getBoolean("webSearchAllowed") ?: true,
            pluginsAllowed = doc.getBoolean("pluginsAllowed") ?: true,
            phoneControlAllowed = doc.getBoolean("phoneControlAllowed") ?: true,
            voiceAllowed = doc.getBoolean("voiceAllowed") ?: true,
            contentSafetyMode = ContentSafetyLevel.fromKey(doc.getString("contentSafetyMode")),
            updatedAt = doc.getLong("updatedAt") ?: System.currentTimeMillis()
        )
    }

    private fun docToUsageSummary(doc: DocumentSnapshot): ChildDailyUsageSummary? {
        val childUid = doc.getString("childUid") ?: doc.id
        val parentUid = doc.getString("parentUid") ?: return null
        val todayLabel = LocalDate.now().toString()
        val docDateLabel = doc.getString("dateLabel").orEmpty()
        val rawUsed = (doc.getLong("usedMinutesToday")?.toInt() ?: 0).coerceIn(0, 1440)
        val weeklyMap = parseWeeklyMinutesJson(doc.getString("weeklyMinutesJson").orEmpty())
        val effectiveToday = if (docDateLabel == todayLabel) rawUsed else (weeklyMap[todayLabel] ?: 0)
        return ChildDailyUsageSummary(
            childUid = childUid,
            parentUid = parentUid,
            dayEpoch = doc.getLong("dayEpoch") ?: LocalDate.now().toEpochDay(),
            dateLabel = docDateLabel.ifBlank { todayLabel },
            usedMinutesToday = effectiveToday,
            weeklyMinutesMap = weeklyMap,
            updatedAt = doc.getLong("updatedAt") ?: 0L
        )
    }

    private fun familyLinkToMap(link: FamilyLinkItem): Map<String, Any> {
        val map = mutableMapOf<String, Any>(
            "linkId" to link.linkId,
            "parentUid" to link.parentUid,
            "parentName" to link.parentName,
            "childUid" to link.childUid,
            "childName" to link.childName,
            "status" to link.status,
            "inviteId" to link.inviteId,
            "createdAt" to link.createdAt,
            "updatedAt" to link.updatedAt
        )
        if (link.parentEmail.isNotBlank()) map["parentEmail"] = link.parentEmail
        if (link.childEmail.isNotBlank()) map["childEmail"] = link.childEmail
        if (link.unlinkedByUid.isNotBlank()) map["unlinkedByUid"] = link.unlinkedByUid
        return map
    }

    private fun restrictionsToMap(cfg: ParentalRestrictionConfig): Map<String, Any> = mapOf(
        "childUid" to cfg.childUid,
        "parentUid" to cfg.parentUid,
        "parentName" to cfg.parentName,
        "dailyLimitEnabled" to cfg.dailyLimitEnabled,
        "dailyLimitMinutes" to cfg.dailyLimitMinutes.coerceIn(5, 1440),
        "quietHoursEnabled" to cfg.quietHoursEnabled,
        "quietStartMinuteOfDay" to cfg.quietStartMinuteOfDay.coerceIn(0, 1439),
        "quietEndMinuteOfDay" to cfg.quietEndMinuteOfDay.coerceIn(0, 1439),
        "quietDaysMask" to cfg.quietDaysMask.coerceIn(0, 127),
        "timezoneId" to cfg.timezoneId.ifBlank { "UTC" },
        "imageGenAllowed" to cfg.imageGenAllowed,
        "webSearchAllowed" to cfg.webSearchAllowed,
        "pluginsAllowed" to cfg.pluginsAllowed,
        "phoneControlAllowed" to cfg.phoneControlAllowed,
        "voiceAllowed" to cfg.voiceAllowed,
        "contentSafetyMode" to cfg.contentSafetyMode.firestoreKey,
        "updatedAt" to cfg.updatedAt
    )

    internal fun parseWeeklyMinutesJson(jsonStr: String): Map<String, Int> {
        if (jsonStr.isBlank()) return emptyMap()
        return runCatching {
            val obj = JSONObject(jsonStr)
            val result = mutableMapOf<String, Int>()
            val keys = obj.keys()
            while (keys.hasNext()) {
                val k = keys.next()
                result[k] = obj.optInt(k, 0).coerceIn(0, 1440)
            }
            result
        }.getOrDefault(emptyMap())
    }

    internal fun encodeWeeklyMinutesJson(map: Map<String, Int>): String {
        val obj = JSONObject()
        map.forEach { (k, v) -> obj.put(k, v.coerceIn(0, 1440)) }
        return obj.toString()
    }

    private fun getFirestore(context: Context): FirebaseFirestore? {
        return try {
            val app = context.applicationContext
            if (FirebaseApp.getApps(app).isEmpty()) return null
            val dbId = app.getString(R.string.firestore_database_id)
            FirebaseFirestore.getInstance(FirebaseApp.getInstance(), dbId)
        } catch (_: Exception) {
            null
        }
    }
}
