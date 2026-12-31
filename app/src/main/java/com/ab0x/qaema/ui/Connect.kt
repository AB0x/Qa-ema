package com.ab0x.qaema.ui

import android.Manifest
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.*
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.ab0x.qaema.R
import com.ab0x.qaema.core.Code
import com.ab0x.qaema.device.*
import com.google.zxing.*
import com.google.zxing.common.HybridBinarizer
import com.google.zxing.qrcode.QRCodeReader
import com.google.zxing.qrcode.QRCodeWriter
import java.util.concurrent.Executors

/**
 * One phone shows a code and the other scans it. Only the scanning phone has to do anything; the first one notices by itself.
 * [given] is a code that came in through a link. It is filled in but never used without a tap.
 */
@Composable
fun Connect(e: Engine, peers: Map<String, Peer>, given: String?, sendText: (String) -> Unit, back: () -> Unit, done: () -> Unit) = ScrollPage(stringResource(R.string.connect), back) {
    val p = LocalPage.current; val c = LocalContext.current; var tab by rememberSaveable { mutableIntStateOf(if (given != null) 1 else 0) }; var me by rememberSaveable { mutableStateOf(e.store.name) }
    var typed by rememberSaveable { mutableStateOf(given?.let(Code::show) ?: "") }; var bad by remember { mutableStateOf<Int?>(null) }; var joined by rememberSaveable { mutableStateOf(false) }; var sure by remember { mutableStateOf<String?>(null) }
    val before = rememberSaveable { peers.keys.joinToString(" ") }; var fresh by rememberSaveable { mutableStateOf(false) }
    val code = remember(joined) { e.store.code }
    val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { e.settingsChanged() }
    LaunchedEffect(Unit) { if (given == null) e.invite(); Access.missing(c).takeIf { it.isNotEmpty() }?.let { ask.launch(it.toTypedArray()) } }
    fun saveName() { if (me.isNotBlank() && me.trim() != e.store.name) e.rename(me) }
    fun go(k: String) { saveName(); joined = true; fresh = true; e.join(k) }
    fun take(raw: String) { val k = Code.clean(raw); when { k == null -> bad = R.string.code_bad; k == e.store.code -> bad = R.string.code_own; peers.isNotEmpty() -> sure = k; else -> go(k) } }

    val found = if (fresh) peers.values.firstOrNull() else peers.values.firstOrNull { it.dev !in before }
    if (found != null) {
        Spacer(Modifier.height(30.dp)); Tick(true, p.line, p.pen, Modifier.size(72.dp)); Spacer(Modifier.height(18.dp))
        Txt(stringResource(R.string.connected_to, found.name), T.title, m = Modifier.semantics { heading(); liveRegion = LiveRegionMode.Polite }); Txt(stringResource(R.string.connected_about), color = p.dim, m = Modifier.padding(top = 6.dp, bottom = 28.dp))
        Act(stringResource(R.string.open_lists), Modifier.fillMaxWidth(), main = true) { saveName(); done() }; return@ScrollPage
    }
    if (joined) {
        Spacer(Modifier.height(30.dp)); Txt(stringResource(R.string.looking), T.strong, m = Modifier.semantics { liveRegion = LiveRegionMode.Polite }); LinearProgressIndicator(Modifier.fillMaxWidth().padding(vertical = 22.dp), color = p.pen, trackColor = p.line)
        Act(stringResource(R.string.open_lists), Modifier.fillMaxWidth()) { done() }; return@ScrollPage
    }
    Choice(listOf(stringResource(R.string.show_code), stringResource(R.string.scan_code)), tab) { tab = it; bad = null }
    Spacer(Modifier.height(18.dp))
    if (tab == 0) {
        LaunchedEffect(Unit) { e.invite() }
        val q = remember(code) { QRCodeWriter().encode(Code.link(code), BarcodeFormat.QR_CODE, 0, 0, mapOf(EncodeHintType.MARGIN to 2)) }; val d = stringResource(R.string.qr_desc)
        Canvas(Modifier.fillMaxWidth(.7f).align(Alignment.CenterHorizontally).aspectRatio(1f).clip(RoundedCornerShape(14.dp)).semantics { contentDescription = d }) { drawRect(Color.White); val s = size.width / q.width; for (y in 0 until q.height) for (x in 0 until q.width) if (q[x, y]) drawRect(Color(0xFF1B1E2E), Offset(x * s, y * s), Size(s + .6f, s + .6f)) }
        Txt(Code.show(code), T.code, m = Modifier.align(Alignment.CenterHorizontally).padding(top = 14.dp))
        Txt(stringResource(R.string.show_about), align = TextAlign.Center, m = Modifier.fillMaxWidth().padding(vertical = 14.dp))
        val msg = stringResource(R.string.code_message, Code.show(code), Code.link(code)); Act(stringResource(R.string.send_code), Modifier.fillMaxWidth()) { saveName(); sendText(msg) }
        Txt(stringResource(R.string.code_warning), T.small, p.dim, Modifier.padding(top = 10.dp))
    } else {
        Scanner { k -> if (sure == null && !joined) take(k) }; Spacer(Modifier.height(18.dp))
        Field(typed, stringResource(R.string.code_hint), stringResource(R.string.their_code), keys = KeyboardOptions(capitalization = KeyboardCapitalization.Characters, autoCorrectEnabled = false, imeAction = ImeAction.Done), done = { take(typed) }) { typed = it.take(20); bad = null }
        bad?.let { Txt(stringResource(it), T.smallStrong, p.alarm, Modifier.padding(top = 8.dp).semantics { liveRegion = LiveRegionMode.Polite }) }
        Spacer(Modifier.height(12.dp)); Act(stringResource(R.string.join), Modifier.fillMaxWidth(), main = true, enabled = typed.isNotBlank()) { take(typed) }
    }
    Spacer(Modifier.height(26.dp)); Field(me, "", stringResource(R.string.your_name), done = ::saveName) { me = it.take(24) }; Txt(stringResource(R.string.your_name_about), T.small, p.dim, Modifier.padding(top = 6.dp))
    DisposableEffect(Unit) { onDispose { saveName() } }
    sure?.let { k -> Ask(stringResource(R.string.connect), stringResource(R.string.join_again, peers.values.joinToString(stringResource(R.string.comma)) { it.name }), stringResource(R.string.join), no = { sure = null }) { sure = null; go(k) } }
}

@Composable
private fun Scanner(found: (String) -> Unit) {
    val c = LocalContext.current; val p = LocalPage.current; val owner = LocalLifecycleOwner.current; var ok by remember { mutableStateOf(c.has(Manifest.permission.CAMERA)) }; val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { ok = it }; val hit by rememberUpdatedState(found)
    if (!ok) { Act(stringResource(R.string.scan_button), Modifier.fillMaxWidth()) { ask.launch(Manifest.permission.CAMERA) }; return }
    val pool = remember { Executors.newSingleThreadExecutor() }; var prov by remember { mutableStateOf<ProcessCameraProvider?>(null) }; DisposableEffect(Unit) { onDispose { prov?.unbindAll(); pool.shutdown() } }; val d = stringResource(R.string.camera_desc)
    AndroidView({ x -> PreviewView(x).apply { implementationMode = PreviewView.ImplementationMode.COMPATIBLE; val f = ProcessCameraProvider.getInstance(x); val main = ContextCompat.getMainExecutor(x)
        f.addListener({ runCatching { val v = f.get(); prov = v; val look = Preview.Builder().build().also { it.surfaceProvider = surfaceProvider }; val read = ImageAnalysis.Builder().setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST).build(); var last = 0L
            read.setAnalyzer(pool) { im -> val y = im.planes[0]; val w = y.rowStride; val b = ByteArray(y.buffer.remaining()).also { a -> y.buffer.get(a) }; val rows = minOf(im.height, b.size / w)
                val t = runCatching { QRCodeReader().decode(BinaryBitmap(HybridBinarizer(PlanarYUVLuminanceSource(b, w, rows, 0, 0, minOf(w, im.width), rows, false)))).text }.getOrNull(); im.close(); val k = t?.let(Code::find); val now = System.currentTimeMillis(); if (k != null && now - last > 2000) { last = now; main.execute { hit(k) } } }
            v.unbindAll(); v.bindToLifecycle(owner, CameraSelector.DEFAULT_BACK_CAMERA, look, read) } }, main) } },
        Modifier.fillMaxWidth().height(260.dp).clip(RoundedCornerShape(14.dp)).background(p.raised).semantics { contentDescription = d })
    Txt(stringResource(R.string.scan_about), T.small, p.dim, Modifier.padding(top = 8.dp))
}
