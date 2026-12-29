package org.synapseworks.pageharbor.viewer

import android.content.Intent
import android.graphics.Bitmap
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.SystemClock
import android.view.WindowManager
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.foundation.Image
import androidx.compose.foundation.gestures.*
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.*
import org.synapseworks.pageharbor.MainActivity
import org.synapseworks.pageharbor.privacy.R
import org.synapseworks.pageharbor.security.*
import org.synapseworks.pageharbor.ui.security.AppLockScreen
import org.synapseworks.pageharbor.ui.theme.PageHarborTheme

class PdfViewerActivity : FragmentActivity() {
    private val lock: AppLockViewModel by viewModels()
    private val auth by lazy { AndroidXAppLockAuthenticationController(this, getString(R.string.viewer_unlock)) }
    private var source by mutableStateOf<Uri?>(null)
    private var generation by mutableIntStateOf(0)
    private var foreground by mutableStateOf(false)

    private var pendingReveal by mutableStateOf<Any?>(null)
    private var resumed = false
    private var privacyCover: ViewerPrivacyCover? = null
    private var legacyPrivacyCover: LegacyViewerPrivacyCover? = null
    @Suppress("StateFlowValueCalledInComposition")
    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        if (Build.VERSION.SDK_INT >= 33) setRecentsScreenshotEnabled(false)
        enableEdgeToEdge()
        generation = state?.getInt("viewer-generation") ?: 0
        source = viewerUri(intent)
        lifecycleScope.launch(Dispatchers.IO) { ViewerLibraryCopy.clean(applicationContext) }
        setContent {
            val protection by lock.state.collectAsState()
            // collectAsState observes policy changes. This synchronous read rejects a stale frame.
            // Keep the cover until Compose has applied the matching screen for this return.
            if (protection != lock.state.value) return@setContent
            val reveal = pendingReveal
            if (reveal != null) SideEffect {
                if (pendingReveal === reveal && foreground && protection == lock.state.value) {
                    pendingReveal = null
                    if (Build.VERSION.SDK_INT >= 31) privacyCover?.uncoverOnDraw()
                    else legacyPrivacyCover?.uncoverOnDraw()
                }
            }
            PageHarborTheme {
                key(generation) {
                    if (protection.phase == AppLockPhase.LOCKED) {
                        AppLockScreen(protection, auth.availability(), { lock.authenticate(auth) },
                            { startActivity(Intent(android.provider.Settings.ACTION_SECURITY_SETTINGS)) }, ::finish)
                    } else {
                        Reader(source, foreground)
                    }
                }
            }
        }
        if (Build.VERSION.SDK_INT >= 31) privacyCover = ViewerPrivacyCover(window.decorView)
        else legacyPrivacyCover = LegacyViewerPrivacyCover(this)
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putInt("viewer-generation", generation)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        source = viewerUri(intent)
        generation++
    }
    // Overview can keep an external caller's live task started while showing our window.
    private fun hideViewer() {
        if (!foreground) return
        if (Build.VERSION.SDK_INT >= 31) {
            privacyCover?.cover()
        } else {
            legacyPrivacyCover?.cover()
        }
        pendingReveal = null
        foreground = false
        // The system credential prompt owns focus during an active authentication attempt.
        if (lock.state.value.phase != AppLockPhase.LOCKED) {
            lock.onAppBackgrounded(SystemClock.elapsedRealtime())
        }
    }

    private fun showViewer() {
        if (foreground || !resumed || !hasWindowFocus()) return
        lock.onAppForegrounded(SystemClock.elapsedRealtime())
        foreground = true
        pendingReveal = Any()
    }

    override fun onResume() {
        super.onResume()
        resumed = true
        showViewer()
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus) showViewer() else hideViewer()
    }

    @androidx.annotation.RequiresApi(29)
    override fun onTopResumedActivityChanged(isTopResumedActivity: Boolean) {
        super.onTopResumedActivityChanged(isTopResumedActivity)
        if (!isTopResumedActivity) hideViewer() else showViewer()
    }

    override fun onUserLeaveHint() {
        hideViewer()
        super.onUserLeaveHint()
    }

    override fun onPause() {
        resumed = false
        hideViewer()
        super.onPause()
    }

    override fun onDestroy() {
        auth.cancel()
        if (Build.VERSION.SDK_INT >= 31) privacyCover?.release()
        super.onDestroy()
    }

    @Composable private fun Reader(uri: Uri?, active: Boolean) {
        val list = rememberLazyListState()
        val visiblePage = remember(list) { derivedStateOf { list.firstVisibleItemIndex + 1 } }
        var zoom by rememberSaveable { mutableFloatStateOf(1f) }
        var fullscreen by rememberSaveable { mutableStateOf(false) }
        var client by remember { mutableStateOf<PdfDisplayClient?>(null) }
        var failed by remember { mutableStateOf(false) }
        var saving by remember { mutableStateOf(false) }
        var saveFailed by remember { mutableStateOf(false) }
        var saved by rememberSaveable { mutableStateOf<String?>(null) }
        val scope = rememberCoroutineScope()
        var copyJob by remember { mutableStateOf<Job?>(null) }
        DisposableEffect(active, client) { onDispose { copyJob?.cancel() } }
        LaunchedEffect(uri, active) {
            failed = uri == null
            if (uri == null || !active) return@LaunchedEffect
            var owner: PdfDisplayClient? = null
            try {
                withContext(Dispatchers.IO) { owner = PdfDisplayClient.open(applicationContext, uri) }
                client = owner
                awaitCancellation()
            } catch (cancelled: CancellationException) { throw cancelled }
            catch (_: Exception) { failed = true }
            finally { client = null; owner?.close() }
        }
        // The system's first immersive-mode prompt temporarily takes focus. Showing the
        // bars on focus loss dismisses that prompt, then immediately opens it again.
        // Keep the bars tied to reader lifetime. Focus still gates all document content.
        DisposableEffect(fullscreen) {
            val controller = WindowCompat.getInsetsController(window, window.decorView)
            if (fullscreen) controller.hide(WindowInsetsCompat.Type.systemBars())
            onDispose { controller.show(WindowInsetsCompat.Type.systemBars()) }
        }
        val open = client
        fun editCopy(id: String) {
            val edit = Intent(this, MainActivity::class.java).setAction(EDIT_VIEWER_COPY)
                .putExtra("ticket", ViewerLibraryCopy.offer(id))
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
            startActivity(edit)
            finish()
        }
        fun copy(edit: Boolean) {
            if (open == null || saving || !foreground) return
            saved?.let { if (edit) editCopy(it); return }
            saving = true
            saveFailed = false
            copyJob = scope.launch {
                try {
                    val id = withContext(Dispatchers.IO) { ViewerLibraryCopy.save(applicationContext, open, getString(R.string.viewer_name)) }
                    saved = id
                    if (edit && active && foreground && client === open && lock.state.value.phase != AppLockPhase.LOCKED) editCopy(id)
                } catch (e: CancellationException) { throw e }
                catch (_: Exception) { saveFailed = true }
                finally { saving = false }
            }
        }
        Surface(modifier = Modifier.fillMaxSize()) {
            Column(Modifier.fillMaxSize().safeDrawingPadding()) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = ::finish) { Icon(Icons.Default.Close, stringResource(R.string.viewer_close)) }
                    Text(if (open == null) stringResource(R.string.viewer_title) else
                        stringResource(R.string.viewer_position, visiblePage.value.coerceAtMost(open.count), open.count),
                        Modifier.weight(1f))
                    IconButton(onClick = { zoom = (zoom / 1.5f).coerceAtLeast(1f) }, enabled = zoom > 1f) {
                        Icon(Icons.Default.Remove, stringResource(R.string.viewer_zoom_out))
                    }
                    IconButton(onClick = { zoom = (zoom * 1.5f).coerceAtMost(3f) }, enabled = open != null && zoom < 3f) {
                        Icon(Icons.Default.Add, stringResource(R.string.viewer_zoom_in))
                    }
                    IconButton(onClick = { fullscreen = !fullscreen }) {
                        Icon(if (fullscreen) Icons.Default.FullscreenExit else Icons.Default.Fullscreen,
                            stringResource(if (fullscreen) R.string.viewer_exit else R.string.viewer_full))
                    }
                }
                when {
                    failed -> Text(stringResource(R.string.viewer_error), Modifier.weight(1f).padding(16.dp))
                    !active || open == null -> Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                        if (active) CircularProgressIndicator()
                    }
                    else -> LazyColumn(Modifier.weight(1f).fillMaxWidth()
                        .pointerInput(open) {
                            awaitEachGesture {
                                awaitFirstDown(requireUnconsumed = false)
                                do {
                                    val event = awaitPointerEvent()
                                    if (event.changes.count { it.pressed } >= 2) {
                                        zoom = (zoom * event.calculateZoom()).coerceIn(1f, 3f)
                                        event.changes.forEach { it.consume() }
                                    }
                                } while (event.changes.any { it.pressed })
                            }
                        }, state = list, verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(open.count, key = { it }) { index ->
                            ViewerPage(open, index, zoom, { zoom = if (zoom == 1f) 2f else 1f }, { failed = true })
                        }
                    }
                }
                if (!fullscreen && open != null && active && !failed) {
                    if (saveFailed) Text(stringResource(R.string.viewer_save_error), Modifier.padding(horizontal = 16.dp))
                    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 8.dp)) {
                        TextButton(onClick = { copy(false) }, enabled = !saving && saved == null) {
                            Text(stringResource(if (saving) R.string.viewer_preparing else if (saved != null) R.string.viewer_saved else R.string.viewer_save))
                        }
                        TextButton(onClick = { copy(true) }, enabled = !saving) { Text(stringResource(R.string.viewer_edit)) }
                    }
                }
            }
        }
    }
}

@Composable
private fun ViewerPage(client: PdfDisplayClient, index: Int, zoom: Float, doubleTap: () -> Unit, error: () -> Unit) {
    var page by remember(client, index) { mutableStateOf<Bitmap?>(null) }
    LaunchedEffect(client, index) {
        try { page = withContext(Dispatchers.IO) { client.render(index) } }
        catch (e: CancellationException) { throw e }
        catch (_: Exception) { error() }
    }
    val image = page
    val onDoubleTap by rememberUpdatedState(doubleTap)
    BoxWithConstraints(Modifier.fillMaxWidth().pointerInput(Unit) { detectTapGestures(onDoubleTap = { onDoubleTap() }) }) {
        val width = maxWidth * zoom
        if (image == null) Spacer(Modifier.fillMaxWidth().height(maxWidth))
        else Box(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState())) {
            Image(image.asImageBitmap(), stringResource(R.string.viewer_page, index + 1),
                Modifier.width(width).height((width * image.height / image.width).coerceIn(64.dp, 10000.dp)), contentScale = ContentScale.Fit)
        }
    }
}
