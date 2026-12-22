package com.example.ui.screens.auth

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.*
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.ui.components.GoogleLogo
import com.example.ui.components.SparkBrandLogo
import com.example.ui.components.SparkCircleAction
import com.example.ui.components.TopChrome
import com.example.ui.theme.*

import android.os.SystemClock
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.ui.autofill.AutofillNode
import androidx.compose.ui.autofill.AutofillType
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalAutofill
import androidx.compose.ui.platform.LocalAutofillTree
import androidx.compose.ui.graphics.SolidColor
import com.google.firebase.FirebaseException
import com.google.firebase.auth.*
import com.google.i18n.phonenumbers.PhoneNumberUtil
import java.util.Locale
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext

internal fun validatedNumber(number: String, region: String, util: PhoneNumberUtil): String? {
    if (!number.matches(Regex("[0-9 ()-]{4,25}"))) return null
    return runCatching {
        val parsed = util.parse(number, region)
        if (!util.isValidNumberForRegion(parsed, region)) null
        else util.format(parsed, PhoneNumberUtil.PhoneNumberFormat.E164)
    }.getOrNull()
}

private data class Country(val region: String, val name: String, val dial: Int)

/** Verification IDs, codes and resend tokens stay in memory and expire with this route. */
@Composable
internal fun PhoneSignIn(back: () -> Unit, success: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var region by rememberSaveable { mutableStateOf(Locale.getDefault().country) }
    var picking by remember { mutableStateOf(false) }
    var number by remember { mutableStateOf("") }
    var destination by remember { mutableStateOf("") }
    var verification by remember { mutableStateOf<String?>(null) }
    var token by remember { mutableStateOf<PhoneAuthProvider.ForceResendingToken?>(null) }
    var digits by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }
    var generation by remember { mutableIntStateOf(0) }
    var waiting by remember { mutableStateOf(false) }
    var checking by remember { mutableStateOf(false) }
    var deadline by remember { mutableLongStateOf(0L) }
    var remaining by remember { mutableIntStateOf(0) }
    val ready = !waiting && !checking
    val util by produceState<PhoneNumberUtil?>(null) {
        value = withContext(Dispatchers.IO) { PhoneNumberUtil.getInstance() }
    }
    val countries = remember(util) {
        util?.let { u -> u.supportedRegions.map {
            Country(it, Locale.Builder().setRegion(it).build().displayCountry, u.getCountryCodeForRegion(it))
        }.sortedBy { it.name } }.orEmpty()
    }
    val country = countries.find { it.region == region }
    DisposableEffect(Unit) { onDispose { generation++ } }
    LaunchedEffect(deadline) {
        do {
            remaining = resendSeconds(deadline, SystemClock.elapsedRealtime())
            if (remaining > 0) delay(500)
        } while (remaining > 0)
    }
    LaunchedEffect(generation, waiting) {
        if (waiting) {
            delay(65_000)
            if (waiting) { generation++; waiting = false; error = AuthIssue.TIMEOUT.display() }
        }
    }

    fun exit() {
        if (checking) return
        generation++
        waiting = false
        if (verification == null) back() else {
            verification = null
            digits = ""
            error = null
        }
    }
    fun verify(credential: PhoneAuthCredential) {
        if (checking) return
        val policy = AuthPolicy.current()
        if (!policy.phone || policy.maintenance) { error = AuthIssue.DISABLED.display(); return }
        checking = true
        waiting = false
        error = null
        scope.launch {
            try {
                finishSignIn(context, FirebaseAuth.getInstance().signInWithCredential(credential).await().user)
            } catch (e: Exception) {
                checking = false
                error = mapAuthErrorMessage(e)
                return@launch
            }
            generation++
            success()
        }
    }
    fun send(resend: Boolean) {
        if (checking || waiting) return
        val policy = AuthPolicy.current()
        val activity = context.findActivity()
        if (!policy.phone || policy.maintenance || activity == null) {
            error = AuthIssue.DISABLED.display()
            return
        }
        val normalized = util?.let { validatedNumber(number, region, it) }
        if (normalized == null) { error = AuthIssue.PHONE.explanation; return }
        if (destination == normalized && SystemClock.elapsedRealtime() < deadline) return
        generation++
        val request = generation
        waiting = true
        error = null
        if (normalized != destination) token = null
        destination = normalized
        val callback = object : PhoneAuthProvider.OnVerificationStateChangedCallbacks() {
            override fun onCodeSent(id: String, resending: PhoneAuthProvider.ForceResendingToken) {
                if (generation != request || checking) return
                token = resending
                verification = id
                digits = ""
                remaining = 60
                deadline = SystemClock.elapsedRealtime() + 60_000
                waiting = false
            }
            override fun onVerificationCompleted(credential: PhoneAuthCredential) {
                if (generation == request) verify(credential)
            }
            override fun onVerificationFailed(e: FirebaseException) {
                if (generation != request || checking) return
                waiting = false
                error = mapAuthErrorMessage(e)
            }
        }
        try {
            val builder = PhoneAuthOptions.newBuilder(FirebaseAuth.getInstance())
                .setActivity(activity).setTimeout(60L, TimeUnit.SECONDS)
                .setPhoneNumber(normalized).setCallbacks(callback)
            if (resend) token?.let { builder.setForceResendingToken(it) }
            PhoneAuthProvider.verifyPhoneNumber(builder.build())
        } catch (e: Exception) {
            waiting = false
            error = mapAuthErrorMessage(e)
        }
    }
    if (picking) {
        CountryPicker(countries, { picking = false }) { item ->
            region = item.region
            picking = false
            error = null
        }
        return
    }
    BackHandler { exit() }
    AuthPage("phone", title = "Phone sign-in", back = ::exit) {
        Spacer(Modifier.height(32.dp))
        val id = verification
        if (id == null) {
            AuthHeading("Your number", "We’ll text you a verification code. Message rates may apply.")
            AuthLink(country?.let { "${it.name}   +${it.dial}  ▾" } ?: "Select country", "choose_region",
                ready && countries.isNotEmpty()) { picking = true }
            AuthField("Phone number", number, "phone_number", ready, KeyboardType.Phone) {
                number = it.take(25)
                error = null
            }
            AuthMessage(error)
            val cooling = remaining > 0 && util?.let { validatedNumber(number,region,it) } == destination
            AuthButton(if (cooling) "Wait $remaining s" else "Continue", "phone_send",
                ready && !cooling && country != null, waiting || checking) { send(false) }
        } else {
            AuthHeading("Enter the code", "Sent to ${maskIdentity(destination)}")
            CodeInput(digits, ready) { digits = it; error = null }
            AuthMessage(error)
            Spacer(Modifier.height(20.dp))
            AuthButton("Verify", "verify_code", ready && digits.length == 6, checking) {
                if (digits.length == 6) verify(PhoneAuthProvider.getCredential(id, digits))
            }
            AuthLink(if (remaining > 0) "Resend in $remaining s" else "Resend code",
                "resend_code", ready && remaining == 0) { send(true) }
            AuthLink("Change number", "change_number", ready, ::exit)
        }
    }

}

@Composable
private fun CountryPicker(countries: List<Country>, close: () -> Unit, select: (Country) -> Unit) {
    val t = LocalSparkTokens.current
    var query by remember { mutableStateOf("") }
    val results = remember(countries, query) {
        val filter = query.trim()
        countries.filter { it.name.contains(filter, true) || "+${it.dial}".contains(filter) }
    }
    BackHandler(onBack = close)
    Column(Modifier.fillMaxSize().background(t.iosBackground).safeDrawingPadding().imePadding(),
        horizontalAlignment = Alignment.CenterHorizontally) {
        TopChrome("Country or region", leading = {
            SparkCircleAction(Icons.AutoMirrored.Outlined.ArrowBack, "Back", onClick = close)
        })
        com.example.ui.components.SparkSearchField(query, { query = it }, "Country or code",
            Modifier.widthIn(max = 480.dp).padding(horizontal = SparkStyle.pageInset, vertical = 8.dp),
            inputTag = "country_search")
        if (results.isEmpty()) Text("No matching countries", color = t.iosSecondaryText)
        val scroll = androidx.compose.foundation.lazy.rememberLazyListState()
        LaunchedEffect(query) { scroll.scrollToItem(0) }
        LazyColumn(Modifier.widthIn(max = 480.dp).fillMaxWidth().weight(1f), state = scroll) {
            items(results, key = { it.region }) { item ->
                Row(Modifier.fillMaxWidth().clickable { select(item) }.heightIn(min = 54.dp)
                    .padding(horizontal = 24.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(item.name, Modifier.weight(1f), style = SparkStyle.row, color = t.iosPrimaryText)
                    Text("+${item.dial}", style = SparkStyle.row, color = t.iosSecondaryText)
                }
            }
        }
    }
}

@OptIn(androidx.compose.ui.ExperimentalComposeUiApi::class)
@Composable
internal fun CodeInput(digits: String, enabled: Boolean, change: (String) -> Unit) {
    val t = LocalSparkTokens.current
    val fillService = LocalAutofill.current
    val tree = LocalAutofillTree.current
    val onFill by rememberUpdatedState(change)
    val allowFill by rememberUpdatedState(enabled)
    val node = remember {
        AutofillNode(autofillTypes = listOf(AutofillType.SmsOtpCode),
            onFill = { if (allowFill) onFill(codeDigits(it)) })
    }
    DisposableEffect(tree, node) {
        tree += node
        onDispose { tree.children.remove(node.id) }
    }
    BasicTextField(value = digits, onValueChange = { change(codeDigits(it)) }, enabled = enabled,
        singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
        visualTransformation = PasswordVisualTransformation(), cursorBrush = SolidColor(Color.Transparent),
        textStyle = SparkStyle.row.copy(color = Color.Transparent),
        modifier = Modifier.fillMaxWidth().testTag("otp")
            .onGloballyPositioned { node.boundingBox = it.boundsInWindow() }
            .onFocusChanged {
                if (it.isFocused && node.boundingBox != null) fillService?.requestAutofillForNode(node)
                else fillService?.cancelAutofillForNode(node)
            }.semantics {
            contentDescription = "Six digit verification code"
            password()
        }, decorationBox = { field ->
            Box(contentAlignment = Alignment.Center) {
                field()
                Row(Modifier.fillMaxWidth().clearAndSetSemantics { }, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    repeat(6) { i ->
                        Box(Modifier.weight(1f).heightIn(min = 54.dp).border(1.dp,
                            if (digits.length == i) t.accentInk else t.iosBorders,
                            androidx.compose.foundation.shape.RoundedCornerShape(12.dp)),
                            contentAlignment = Alignment.Center) {
                            Text(digits.getOrNull(i)?.toString().orEmpty(), color = t.iosPrimaryText, fontSize = 20.sp)
                        }
                    }
                }
            }
        })
}
