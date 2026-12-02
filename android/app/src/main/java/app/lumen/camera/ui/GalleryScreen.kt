package app.lumen.camera.ui

import android.content.Intent
import android.graphics.Bitmap
import android.widget.MediaController
import android.widget.VideoView
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.GridView
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import app.lumen.camera.storage.MediaItem
import app.lumen.camera.storage.MediaLibrary
import app.lumen.camera.ui.theme.LocalHaptics
import app.lumen.camera.ui.theme.LumenColors
import app.lumen.camera.ui.theme.LumenType
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.abs

/**
 * Built-in media browser for Lumen's captures: swipe between photos and videos (newest first),
 * pinch / double-tap to zoom, swipe down to close, grid of everything, share, details, delete.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun GalleryScreen(onClose: () -> Unit, onChanged: () -> Unit) {
    val ctx = LocalContext.current
    val items = remember { mutableStateListOf<MediaItem>() }
    var loaded by remember { mutableStateOf(false) }
    var grid by remember { mutableStateOf(false) }
    var chrome by remember { mutableStateOf(true) }
    var info by remember { mutableStateOf<MediaItem?>(null) }
    var confirmDelete by remember { mutableStateOf<MediaItem?>(null) }
    var startIndex by remember { mutableIntStateOf(0) }
    val scope = rememberCoroutineScope()
    val h = LocalHaptics.current
    LaunchedEffect(Unit) {
        val list = withContext(Dispatchers.IO) { MediaLibrary.list(ctx) }
        items.clear(); items.addAll(list); loaded = true
    }
    val pager = rememberPagerState(initialPage = 0) { items.size }
    LaunchedEffect(startIndex) { if (items.isNotEmpty()) pager.scrollToPage(startIndex.coerceIn(0, items.lastIndex)) }
    val deleteLauncher = rememberLauncherForActivityResult(ActivityResultContracts.StartIntentSenderForResult()) { res ->
        if (res.resultCode == android.app.Activity.RESULT_OK) {
            scope.launch {
                val list = withContext(Dispatchers.IO) { MediaLibrary.list(ctx) }
                items.clear(); items.addAll(list); onChanged()
            }
        }
    }
    // swipe down to dismiss
    val dragY = remember { Animatable(0f) }
    val density = LocalDensity.current
    val dismissPx = with(density) { 140.dp.toPx() }

    BackHandler {
        when {
            info != null -> info = null
            grid -> grid = false
            else -> onClose()
        }
    }

    Box(
        Modifier.fillMaxSize()
            .background(Color.Black.copy(alpha = (1f - abs(dragY.value) / (dismissPx * 3)).coerceIn(0f, 1f)))
            .semantics { contentDescription = "Gallery screen" },
    ) {
        if (loaded && items.isEmpty()) {
            Column(Modifier.align(Alignment.Center), horizontalAlignment = Alignment.CenterHorizontally) {
                Text("No photos yet", style = LumenType.Title.copy(color = Color.White))
                Spacer(Modifier.height(6.dp))
                Text("Photos and videos you take with Lumen appear here.", style = LumenType.Subhead.copy(color = LumenColors.TextDim))
            }
        }
        if (grid) {
            LazyVerticalGrid(
                GridCells.Adaptive(110.dp), Modifier.fillMaxSize().statusBarsPadding(),
                contentPadding = PaddingValues(top = 56.dp, bottom = 24.dp, start = 2.dp, end = 2.dp),
                horizontalArrangement = Arrangement.spacedBy(2.dp), verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                itemsIndexed(items, key = { _, it -> it.id }) { i, item ->
                    val thumb by produceState<Bitmap?>(null, item.id) { value = withContext(Dispatchers.IO) { MediaLibrary.thumbnail(ctx, item, 256) } }
                    Box(
                        Modifier.aspectRatio(1f).background(LumenColors.Surface)
                            .clickable { h.tap(); startIndex = i; grid = false }
                            .semantics { contentDescription = "Item ${item.name}" },
                    ) {
                        thumb?.let { Image(it.asImageBitmap(), null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop) }
                        if (item.isVideo) Text("%d:%02d".format(item.durationMs / 60000, (item.durationMs / 1000) % 60),
                            style = LumenType.Caption.copy(color = Color.White), modifier = Modifier.align(Alignment.BottomEnd).padding(4.dp))
                    }
                }
            }
        } else if (items.isNotEmpty()) {
            HorizontalPager(
                pager, Modifier.fillMaxSize().graphicsLayer {
                    translationY = dragY.value
                    val s = 1f - (abs(dragY.value) / (dismissPx * 6)).coerceIn(0f, 0.25f)
                    scaleX = s; scaleY = s
                },
                reverseLayout = true, beyondViewportPageCount = 1, key = { items.getOrNull(it)?.id ?: it },
            ) { page ->
                val item = items.getOrNull(page) ?: return@HorizontalPager
                MediaPage(item, pager.currentPage == page, onTap = { chrome = !chrome },
                    onDismissDrag = { dy -> scope.launch { dragY.snapTo(dragY.value + dy) } },
                    onDismissEnd = {
                        scope.launch {
                            if (abs(dragY.value) > dismissPx) { h.tap(); onClose() } else dragY.animateTo(0f, spring(dampingRatio = 0.8f))
                        }
                    })
            }
        }
        // top bar
        AnimatedVisibility(chrome || grid, enter = fadeIn(tween(150)), exit = fadeOut(tween(150)), modifier = Modifier.align(Alignment.TopCenter)) {
            Row(
                Modifier.fillMaxWidth().background(Color.Black.copy(alpha = 0.55f)).statusBarsPadding().height(52.dp).padding(horizontal = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                ChromeButton(Icons.AutoMirrored.Outlined.ArrowBack, "Close gallery") { if (grid) grid = false else onClose() }
                val cur = items.getOrNull(pager.currentPage)
                Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                    if (grid) Text("All captures · ${items.size}", style = LumenType.Headline.copy(color = Color.White))
                    else if (cur != null) {
                        val d = java.util.Date(cur.dateMs)
                        Text(java.text.DateFormat.getDateInstance(java.text.DateFormat.MEDIUM).format(d), style = LumenType.Headline.copy(color = Color.White))
                        Text(java.text.DateFormat.getTimeInstance(java.text.DateFormat.SHORT).format(d), style = LumenType.Caption.copy(color = LumenColors.TextDim))
                    }
                }
                ChromeButton(Icons.Outlined.GridView, "All captures") { h.tap(); grid = !grid }
            }
        }
        // bottom bar
        AnimatedVisibility(chrome && !grid && items.isNotEmpty(), enter = fadeIn(tween(150)), exit = fadeOut(tween(150)),
            modifier = Modifier.align(Alignment.BottomCenter)) {
            Row(
                Modifier.fillMaxWidth().background(Color.Black.copy(alpha = 0.55f)).navigationBarsPadding().height(56.dp).padding(horizontal = 12.dp),
                horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically,
            ) {
                ChromeButton(Icons.Outlined.Share, "Share") {
                    items.getOrNull(pager.currentPage)?.let { item ->
                        val send = Intent(Intent.ACTION_SEND).setType(item.mime).putExtra(Intent.EXTRA_STREAM, item.uri)
                            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                        ctx.startActivity(Intent.createChooser(send, "Share").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                    }
                }
                ChromeButton(Icons.Outlined.Info, "Details") { info = items.getOrNull(pager.currentPage) }
                ChromeButton(Icons.Outlined.Delete, "Delete") { h.tap(); confirmDelete = items.getOrNull(pager.currentPage) }
            }
        }
        // details sheet
        AnimatedVisibility(info != null, enter = slideInVertically { it } + fadeIn(), exit = slideOutVertically { it } + fadeOut(),
            modifier = Modifier.align(Alignment.BottomCenter)) {
            val item = info
            val rows by produceState(emptyList<Pair<String, String>>(), item) {
                value = if (item == null) emptyList() else withContext(Dispatchers.IO) { MediaLibrary.details(ctx, item) }
            }
            Column(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(topStart = 22.dp, topEnd = 22.dp)).background(LumenColors.Surface)
                    .navigationBarsPadding().padding(20.dp).semantics { contentDescription = "Details sheet" },
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Details", style = LumenType.Title.copy(color = Color.White), modifier = Modifier.weight(1f))
                    TextButton(onClick = { info = null }) { Text("Done", style = LumenType.Headline.copy(color = LumenColors.Accent)) }
                }
                rows.forEach { (k, v) ->
                    Row(Modifier.fillMaxWidth().padding(vertical = 6.dp)) {
                        Text(k, style = LumenType.Subhead.copy(color = LumenColors.TextDim), modifier = Modifier.width(96.dp))
                        Text(v, style = LumenType.Subhead.copy(color = Color.White))
                    }
                }
            }
        }
    }
    confirmDelete?.let { item ->
        AlertDialog(
            onDismissRequest = { confirmDelete = null },
            containerColor = LumenColors.SurfaceHigh,
            title = { Text(if (item.isVideo) "Delete this video?" else "Delete this photo?", style = LumenType.Headline.copy(color = Color.White)) },
            text = { Text("It will be removed from your phone. This can't be undone.", style = LumenType.Subhead.copy(color = LumenColors.TextDim)) },
            confirmButton = {
                TextButton(onClick = {
                    confirmDelete = null
                    scope.launch {
                        val sender = withContext(Dispatchers.IO) { MediaLibrary.delete(ctx, item) }
                        if (sender != null) deleteLauncher.launch(IntentSenderRequest.Builder(sender).build())
                        else {
                            items.remove(item)
                            onChanged()
                            if (items.isEmpty()) onClose()
                        }
                    }
                }) { Text("Delete", style = LumenType.Headline.copy(color = LumenColors.Destructive)) }
            },
            dismissButton = { TextButton(onClick = { confirmDelete = null }) { Text("Cancel", style = LumenType.Headline.copy(color = Color.White)) } },
        )
    }
}

@Composable
private fun ChromeButton(icon: androidx.compose.ui.graphics.vector.ImageVector, desc: String, onClick: () -> Unit) {
    Box(Modifier.size(44.dp).clip(CircleShape).clickable(onClick = onClick).semantics { contentDescription = desc }, contentAlignment = Alignment.Center) {
        Icon(icon, null, tint = Color.White)
    }
}

/** One page: zoomable photo, or a video with a play button that switches to a player. */
@Composable
private fun MediaPage(item: MediaItem, active: Boolean, onTap: () -> Unit, onDismissDrag: (Float) -> Unit, onDismissEnd: () -> Unit) {
    val ctx = LocalContext.current
    val maxSide = 2400
    val bmp by produceState<Bitmap?>(null, item.id) {
        value = withContext(Dispatchers.IO) {
            if (item.isVideo) MediaLibrary.thumbnail(ctx, item, 1080) else MediaLibrary.loadImage(ctx, item, maxSide)
        }
    }
    var scale by remember(item.id) { mutableStateOf(1f) }
    var offset by remember(item.id) { mutableStateOf(Offset.Zero) }
    var playing by remember(item.id) { mutableStateOf(false) }
    LaunchedEffect(active) { if (!active) { playing = false; scale = 1f; offset = Offset.Zero } }
    val animScale by animateFloatAsState(scale, spring(dampingRatio = 0.8f, stiffness = 500f), label = "zoom")
    Box(
        Modifier.fillMaxSize()
            .pointerInput(item.id) {
                detectTapGestures(
                    onTap = { onTap() },
                    onDoubleTap = { p ->
                        if (item.isVideo) return@detectTapGestures
                        if (scale > 1.05f) { scale = 1f; offset = Offset.Zero }
                        else { scale = 2.5f; offset = (Offset(size.width / 2f, size.height / 2f) - p) * 1.5f }
                    },
                )
            }
            .pointerInput(item.id, scale) {
                if (scale > 1.01f) {
                    detectTransformGestures { _, pan, zoom, _ ->
                        scale = (scale * zoom).coerceIn(1f, 6f)
                        offset = if (scale <= 1.01f) Offset.Zero else offset + pan
                    }
                } else {
                    // at 1x only a two-finger pinch is taken; one-finger drags go to the pager / dismiss
                    awaitEachGesture {
                        awaitFirstDown(requireUnconsumed = false)
                        while (true) {
                            val ev = awaitPointerEvent()
                            if (ev.changes.none { it.pressed }) break
                            if (ev.changes.count { it.pressed } >= 2) {
                                val z = ev.calculateZoom()
                                if (z != 1f) { scale = (scale * z).coerceIn(1f, 6f); ev.changes.forEach { it.consume() } }
                            }
                        }
                    }
                }
            }
            .pointerInput(item.id, scale) {
                if (scale <= 1.01f) detectVerticalDragGestures(onDragEnd = onDismissEnd, onDragCancel = onDismissEnd) { ch, dy ->
                    ch.consume(); onDismissDrag(dy)
                }
            },
        contentAlignment = Alignment.Center,
    ) {
        if (playing && item.isVideo) {
            AndroidView(
                factory = { c ->
                    VideoView(c).apply {
                        setVideoURI(item.uri)
                        val mc = MediaController(c)
                        mc.setAnchorView(this)
                        setMediaController(mc)
                        setOnPreparedListener { it.isLooping = false; start() }
                    }
                },
                modifier = Modifier.fillMaxWidth().aspectRatio(if (item.height > 0) item.width.toFloat() / item.height else 16f / 9f),
                onRelease = { it.stopPlayback() },
            )
        } else {
            bmp?.let {
                Image(
                    it.asImageBitmap(), item.name,
                    Modifier.fillMaxSize().graphicsLayer {
                        scaleX = animScale; scaleY = animScale
                        translationX = offset.x; translationY = offset.y
                    },
                    contentScale = ContentScale.Fit,
                )
            }
            if (item.isVideo) {
                Box(
                    Modifier.size(72.dp).clip(CircleShape).background(Color.Black.copy(alpha = 0.45f))
                        .clickable { playing = true }.semantics { contentDescription = "Play video" },
                    contentAlignment = Alignment.Center,
                ) { Icon(Icons.Outlined.PlayArrow, null, tint = Color.White, modifier = Modifier.size(40.dp)) }
            }
        }
    }
}
