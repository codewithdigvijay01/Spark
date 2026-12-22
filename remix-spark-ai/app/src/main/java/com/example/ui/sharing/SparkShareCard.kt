package com.example.ui.sharing

import android.content.Intent
import androidx.compose.animation.core.*
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.TransformOrigin
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.ui.components.SparkCircleAction
import com.example.ui.theme.*
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

internal val LocalShareCards = staticCompositionLocalOf<ShareCardController?> { null }

@Stable
class ShareCardController(private val uri: MutableState<String?>, private val choose: () -> Unit) {
    val selected get() = uri.value?.let(Uri::parse)
    var message by mutableStateOf<String?>(null)
        private set
    val visible get() = selected != null || message != null
    fun fromMessage(text: String) {
        if (text.isBlank()) return
        uri.value = null
        message = text.take(6001)
    }
    fun open(source: Uri?) {
        message = null
        if (source == null) choose() else if (source.scheme == "content") uri.value = source.toString()
    }
    fun close() { uri.value = null; message = null }
}

@Composable
fun rememberShareCardController(account: String?): ShareCardController {
    val source = rememberSaveable(account) { mutableStateOf<String?>(null) }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) source.value = uri.toString()
    }
    return remember(source, picker) {
        ShareCardController(source) { picker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) }
    }
}

@Composable
fun SparkShareCardEditor(controller: ShareCardController) {
    val uri = controller.selected
    val message = controller.message
    if (uri == null && message == null) return
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val t = LocalSparkTokens.current
    key(uri, message) {
        var image by remember { mutableStateOf<CardImage?>(null) }
        var notice by remember { mutableStateOf<String?>(null) }
        var busy by remember { mutableStateOf(false) }
        val style = CardStyle()
        LaunchedEffect(uri, message) {
            try { image = withContext(Dispatchers.IO) {
                if (message != null) LocalCards.message(context, message) else LocalCards.load(context, requireNotNull(uri))
            } }
            catch (e: CancellationException) { throw e }
            catch (_: Exception) { notice = "Couldn’t read this image. Choose it again or try another." }
        }
        var destination by rememberSaveable { mutableStateOf<String?>(null) }
        val save = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("image/png")) { file ->
            destination = file?.toString()
        }
        LaunchedEffect(destination, image) {
            val file = destination?.let(Uri::parse) ?: return@LaunchedEffect
            val content = image ?: return@LaunchedEffect
            busy = true
            try {
                withContext(Dispatchers.IO) {
                    requireNotNull(context.contentResolver.openOutputStream(file, "w")).buffered().use {
                        SparkCardRenderer.write(content, style, it)
                    }
                }
                notice = "Card saved"
            } catch (e: CancellationException) { throw e }
            catch (_: Exception) { notice = "Couldn’t save the card. Choose another location." }
            finally { busy = false; destination = null }
        }
        val close = { if (!busy) controller.close() }
        Dialog(onDismissRequest = close,
            properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
            Column(Modifier.fillMaxSize().background(t.iosBackground).safeDrawingPadding().testTag("card_editor")) {
                Row(Modifier.padding(horizontal = 10.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                    SparkCircleAction(Icons.Outlined.Close, "Close share preview", enabled = !busy, onClick = close)
                    Box(Modifier.weight(1f), contentAlignment = Alignment.Center) {
                        Text("Share card", style = SparkStyle.title, color = t.iosPrimaryText)
                    }
                    SparkCircleAction(Icons.Outlined.PhotoLibrary, "Choose another image", enabled = !busy) { controller.open(null) }
                }
                val content = image
                if (content == null) {
                    Box(Modifier.fillMaxWidth().weight(1f), contentAlignment = Alignment.Center) {
                        if (notice == null) CircularProgressIndicator(color = t.brand)
                        else Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Text(notice.orEmpty(), style = SparkStyle.row, color = t.iosPrimaryText, modifier = Modifier.padding(20.dp))
                            TextButton({ controller.open(null) }) { Text("Choose image", color = t.accentInk) }
                        }
                    }
                } else {
                    CardControls(content, style, notice, busy,
                        onSave = { save.launch("Spark-card.png") },
                        onShare = {
                            busy = true
                            scope.launch {
                                try {
                                    val intent = withContext(Dispatchers.IO) { LocalCards.shareIntent(context, content, style) }
                                    context.startActivity(Intent.createChooser(intent, "Share Spark card"))
                                } catch (e: CancellationException) { throw e }
                                catch (_: Exception) { notice = "Couldn’t open sharing. Try saving the image." }
                                finally { busy = false }
                            }
                        })
                }
            }
        }
    }
}

@Composable
internal fun ColumnScope.CardControls(
    content: CardImage, style: CardStyle, notice: String?, busy: Boolean,
    onSave: () -> Unit, onShare: () -> Unit
) {
    val t = LocalSparkTokens.current
    val reduced by com.example.util.UiPrefs.reduceMotionFlow.collectAsState()
    val grow = remember(content) { Animatable(if (reduced) 1f else .83f) }
    LaunchedEffect(content, reduced) {
        if (reduced) grow.snapTo(1f)
        else grow.animateTo(1f, spring(dampingRatio = .79f, stiffness = 420f))
    }
    val height = SparkCardRenderer.height(content.source, style.layout)
    Box(Modifier.weight(1f).fillMaxWidth().padding(horizontal = 22.dp, vertical = 6.dp), contentAlignment = Alignment.Center) {
        Canvas(Modifier.aspectRatio(SparkCardRenderer.width.toFloat() / height)
            .graphicsLayer {
                transformOrigin = TransformOrigin(.5f, 0f)
                scaleX = grow.value
                scaleY = grow.value
            }.testTag("card_preview").semantics {
                contentDescription = "Spark image card. Only this preview will be shared."
            }) {
            drawIntoCanvas {
                val canvas = it.nativeCanvas
                val scale = size.width / SparkCardRenderer.width
                canvas.save()
                canvas.scale(scale, scale)
                SparkCardRenderer.draw(canvas, content.source, content.logo, content.field, style)
                canvas.restore()
            }
        }
    }
    Text(notice ?: "Only the card above will be shared. Check it for private details.",
        color = t.iosSecondaryText, style = SparkStyle.hint,
        modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite }.padding(horizontal = 22.dp, vertical = 8.dp))
    Row(Modifier.padding(horizontal = 18.dp, vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        OutlinedButton(onSave, enabled = !busy, modifier = Modifier.weight(1f).heightIn(min = 51.dp).testTag("card_save")) {
            Text("Save PNG", color = t.iosPrimaryText)
        }
        Button(onShare, enabled = !busy, modifier = Modifier.weight(1f).heightIn(min = 51.dp).testTag("card_share"),
            colors = ButtonDefaults.buttonColors(containerColor = t.iosPrimaryText, contentColor = t.iosBackground)) {
            if (busy) CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
            else Text("Share")
        }
    }
}

@Composable
internal fun CapturePreference(close: () -> Unit) {
    val context = LocalContext.current
    val manager = com.example.util.ScreenshotDetectionManager
    val value = manager.cooldown(context)
    AlertDialog(onDismissRequest = close,
        title = { Text("Screenshot reminders") },
        text = {
            Column {
                Text("Show a private share prompt during a chat on supported phones. Choose the quiet time after the last capture.")
                listOf(0, 12, 30, 60).forEach { seconds ->
                    Row(Modifier.fillMaxWidth().clickable {
                        manager.setCooldown(context, seconds)
                        close()
                    }.heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically) {
                        RadioButton(value == seconds, null)
                        Text(if (seconds == 0) "Off" else "$seconds seconds", Modifier.padding(start = 12.dp))
                    }
                }
            }
        }, confirmButton = { TextButton(close) { Text("Cancel") } })
}
