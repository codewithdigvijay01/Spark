package com.example.ui.screens.auth

import androidx.compose.animation.core.withInfiniteAnimationFrameNanos
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import com.example.data.navigation.SparkPlace
import com.example.ui.theme.LocalSparkTokens
import com.example.ui.theme.SparkStyle
import com.example.util.UiPrefs
import kotlinx.coroutines.isActive

internal val welcomeHeadingFont = androidx.compose.ui.text.font.FontFamily(
    androidx.compose.ui.text.font.Font(com.example.R.font.plus_jakarta_sans)
)

private data class CardSpec(val label: String, val icon: ImageVector, val tint: Color)
private val blue = Color(0xFF548BE3)
private val gold = Color(0xFFF0A757)
private val violet = Color(0xFF9480D6)
private val mint = Color(0xFF53A77D)

private data class Feature(val place: SparkPlace, val cards: List<CardSpec>) {
    val lines = listOf("INTRODUCING") + place.label.uppercase().split(" ")
    val description = place.label + ". " + cards.joinToString { it.label }
}

private val features = with(Icons.Outlined) {
    listOf(
        Feature(SparkPlace.PROJECTS, listOf(
            CardSpec("Project chats", Folder, gold), CardSpec("Context", Layers, violet),
            CardSpec("Files", Description, blue))),
        Feature(SparkPlace.CODE, listOf(
            CardSpec("Build", Terminal, Color(0xFF545251)), CardSpec("Editor", Code, violet),
            CardSpec("Preview", CheckCircle, mint))),
        Feature(SparkPlace.CHAT, listOf(
            CardSpec("Voice", Mic, SparkStyle.Coral), CardSpec("Web search", Public, blue),
            CardSpec("History", History, violet))),
        Feature(SparkPlace.HUB, listOf(
            CardSpec("Tools", GridView, violet), CardSpec("Pin tabs", PushPin, gold),
            CardSpec("Reorder", SwapVert, blue))),
        Feature(SparkPlace.SHARE, listOf(
            CardSpec("Photo", Photo, blue), CardSpec("Style", Palette, SparkStyle.Coral),
            CardSpec("Share", Share, mint)))
    )
}

internal const val SCENE_MS = 5600
private const val SLIDE_MS = 800
private const val HOLD_MS = SCENE_MS - SLIDE_MS
private const val STILL_MS = 4100f
private val loopMs = (features.size + 1) * SCENE_MS

/** Read the clock in draw/layer scopes. Recompose the scene list only at a slide boundary. */
@Stable
internal class WelcomeClock {
    var elapsed by mutableFloatStateOf(0f)
    val scene by derivedStateOf { elapsed.toInt() / SCENE_MS }
    val sliding by derivedStateOf { elapsed % SCENE_MS >= HOLD_MS }
    val shift by derivedStateOf { ease((elapsed % SCENE_MS - HOLD_MS) / SLIDE_MS) }
    val centered by derivedStateOf {
        when (scene) {
            0 -> shift
            features.size -> 1f - shift
            else -> 1f
        }
    }
    fun advance(deltaMillis: Float) {
        elapsed = (elapsed + deltaMillis) % loopMs
    }
}

@Composable
internal fun rememberWelcomeClock(allowed: Boolean, busy: Boolean): WelcomeClock {
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val context = LocalContext.current
    val reduce by UiPrefs.reduceMotionFlow.collectAsState()
    val battery by UiPrefs.batteryFriendlyModeFlow.collectAsState()
    val still = !allowed || reduce || battery
    val clock = remember(still) { WelcomeClock().apply { if (still) elapsed = STILL_MS } }
    LaunchedEffect(lifecycle, clock, busy) {
        if (busy || still) return@LaunchedEffect
        lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            if (UiPrefs.shouldReduceMotionOrBatterySaver(context)) {
                clock.elapsed = STILL_MS
                return@repeatOnLifecycle
            }
            // A fresh timestamp on resume excludes time spent behind another activity.
            var last = withInfiniteAnimationFrameNanos { it }
            while (isActive) {
                val now = withInfiniteAnimationFrameNanos { it }
                clock.advance((now - last) / 1_000_000f)
                last = now
            }
        }
    }
    return clock
}

@Composable
internal fun WelcomeHeader(clock: WelcomeClock) {
    BoxWithConstraints(Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 12.dp)) {
        val availablePx = constraints.maxWidth
        Text("SPARK", fontSize = 14.sp, lineHeight = 20.sp, fontWeight = FontWeight.Bold,
            fontFamily = welcomeHeadingFont, letterSpacing = 3.3.sp, color = LocalSparkTokens.current.iosPrimaryText,
            modifier = Modifier.align(Alignment.Center).graphicsLayer {
                translationX = (size.width - availablePx) * .5f * (1f - clock.centered)
            }.testTag("welcome_wordmark"))
    }
}

@Composable
internal fun WelcomeHero(clock: WelcomeClock) {
    val t = LocalSparkTokens.current
    val index = clock.scene
    val description = features.getOrNull(index - 1)?.description ?: "Spark"
    Box(Modifier.fillMaxSize().testTag("welcome_hero").clipToBounds()
        .clearAndSetSemantics { contentDescription = description }
        .drawWithCache {
            val glow = Brush.radialGradient(
                listOf(Color(0xFFFF774B).copy(alpha = if (t.isDark) .105f else .085f), Color.Transparent),
                center = Offset(size.width * .5f, size.height * .49f), radius = size.minDimension * .59f
            )
            onDrawBehind { drawRect(glow) }
        }) {
        HeroLayer(clock, index, incoming = false)
        if (clock.sliding) HeroLayer(clock, (index + 1) % (features.size + 1), incoming = true)
    }
}

@Composable
private fun HeroLayer(clock: WelcomeClock, index: Int, incoming: Boolean) {
    val feature = features.getOrNull(index - 1)
    val ink = LocalSparkTokens.current.iosPrimaryText
    BoxWithConstraints(Modifier.fillMaxSize().graphicsLayer {
        translationX = ((if (incoming) 1f else 0f) - clock.shift) * size.width
    }) {
        WelcomeDots(feature?.lines.orEmpty(), ink) { if (incoming) 0f else clock.elapsed }
        if (feature != null) {
            val compact = maxHeight < 240.dp || maxWidth < 345.dp || LocalDensity.current.fontScale > 1.25f
            val pad = (maxWidth * .085f).coerceIn(14.dp, 44.dp)
            val edge = (maxHeight * .155f - if (compact) 16.dp else 21.dp).coerceAtLeast(9.dp)
            val cards = feature.cards

            SceneCard(cards[0], compact, -9f, Modifier.align(Alignment.TopStart)
                .padding(start = pad, top = edge))
            if (!compact) {
                SceneCard(cards[1], compact, 8f, Modifier.align(Alignment.TopEnd)
                    .padding(end = pad, top = edge + if (compact) 1.dp else 8.dp))
            }
            SceneCard(cards[2], compact, -7f, Modifier.align(Alignment.BottomEnd)
                .padding(end = pad, bottom = edge))
        }
    }
}

@Composable
private fun SceneCard(card: CardSpec, compact: Boolean, angle: Float, modifier: Modifier) {
    val t = LocalSparkTokens.current
    val shape = RoundedCornerShape(9.dp)
    // Decorative miniatures share one accessible description on the hero.
    val type = minOf(LocalDensity.current.fontScale, 1.25f) / LocalDensity.current.fontScale
    Row(modifier.graphicsLayer { rotationZ = angle }
        .shadow(if (t.isDark) 2.dp else 7.dp, shape, ambientColor = Color(0x55432E27),
            spotColor = Color(0x57432E27))
        .background(t.iosInputBackground, shape)
        .border(.65.dp, t.iosBorders.copy(alpha = .5f), shape)
        .padding(horizontal = if (compact) 8.dp else 13.dp, vertical = if (compact) 7.dp else 11.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        Icon(card.icon, null, Modifier.size(if (compact) 17.dp else 23.dp),
            tint = if (t.isDark && card.icon == Icons.Outlined.Terminal) SparkStyle.Mist else card.tint)
        Text(card.label, fontSize = ((if (compact) 10.5f else 12f) * type).sp, lineHeight = (15f * type).sp,
            fontWeight = FontWeight.Medium, color = t.iosPrimaryText, maxLines = 1)
    }
}
