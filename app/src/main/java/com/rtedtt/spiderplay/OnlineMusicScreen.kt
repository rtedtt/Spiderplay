@file:kotlin.OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class, androidx.compose.material3.ExperimentalMaterial3Api::class)

package com.rtedtt.spiderplay

import androidx.compose.foundation.verticalScroll
import android.Manifest
import android.app.PictureInPictureParams
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.os.SystemClock
import android.speech.RecognizerIntent
import android.util.Rational
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.foundation.lazy.LazyRow
import androidx.core.content.ContextCompat
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.viewinterop.AndroidView
import androidx.media3.ui.PlayerView
import androidx.media3.ui.AspectRatioFrameLayout
import android.view.LayoutInflater
import androidx.media3.exoplayer.ExoPlayer
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.style.TextAlign
import android.net.Uri
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.pager.VerticalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.foundation.lazy.itemsIndexed
import coil.compose.AsyncImage


/** تقدير حجم البيانات التقريبي لمقطع صوتي بجودة معيّنة. */
fun approxSizeText(durationMs: Long, kbps: Int): String {
    val mb = durationMs / 1000.0 * kbps / 8.0 / 1024.0
    return String.format(java.util.Locale.US, "~%.1f MB", mb)
}

/**
 * تبويب «أونلاين» على طريقة Snaptube: بحث مفتوح بتصفح لا نهائي، تبويبات (الكل | YouTube | Google | Shorts)،
 * متصفح مدمج مع زر تحميل عائم، ولصق أي رابط في شريط البحث.
 */
@Composable
fun OnlineMusicScreen(vm: SpiderViewModel, onGoLibrary: () -> Unit, onClose: () -> Unit) {
    val s = LocalSpider.current
    val keyboard = LocalSoftwareKeyboardController.current
    val context = LocalContext.current
    var web by remember { mutableStateOf<WebView?>(null) }
    var clipId by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(Unit) { clipId = vm.clipboardVideoId() }
    BackHandler(enabled = vm.onlineTab == OnlineTab.GOOGLE && web?.canGoBack() == true) { web?.goBack() }
    LaunchedEffect(vm.webQuery) { if (vm.webQuery.isNotBlank()) web?.loadUrl("https://www.google.com/search?q=" + Uri.encode(vm.webQuery)) }

    ThemedBackground(s.primary, s.secondary) {
        Column(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding().padding(horizontal = 14.dp)) {
            Row(Modifier.fillMaxWidth().padding(top = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = onClose) { Icon(Icons.Rounded.KeyboardArrowDown, "رجوع", tint = Color.White, modifier = Modifier.size(30.dp)) }
                Text("أونلاين ☁️", color = Color.White, fontSize = 20.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                Text("صوت وفيديو • بث يوفّر الباقة", color = Color.White.copy(alpha = 0.55f), fontSize = 11.sp)
            }
            // تبويبات علوية
            Row(Modifier.horizontalScroll(rememberScrollState()).padding(top = 4.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OnlineTab.entries.forEach { t -> GlassCategoryPill(t.label, vm.onlineTab == t) { vm.selectOnlineTab(t) } }
            }
            // شريط البحث (يقبل لصق أي رابط)
            GlassCard(Modifier.fillMaxWidth().padding(top = 8.dp), cornerRadius = 26.dp, fillAlpha = 0.2f) {
                Row(Modifier.padding(horizontal = 14.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Rounded.Search, null, tint = s.primary)
                    Spacer(Modifier.width(8.dp))
                    Box(Modifier.weight(1f).heightIn(min = 46.dp), contentAlignment = Alignment.CenterStart) {
                        if (vm.onlineQuery.isEmpty()) Text("ابحث أو الصق رابطاً…", color = Color.White.copy(alpha = 0.45f), fontSize = 15.sp)
                        BasicTextField(
                            value = vm.onlineQuery, onValueChange = { vm.onlineQuery = it }, singleLine = true,
                            textStyle = androidx.compose.ui.text.TextStyle(color = Color.White, fontSize = 15.sp),
                            cursorBrush = SolidColor(s.primary),
                            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                            keyboardActions = KeyboardActions(onSearch = { keyboard?.hide(); vm.searchOnline(vm.onlineQuery) }),
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                    if (vm.onlineQuery.isNotEmpty()) IconButton(onClick = { vm.onlineQuery = "" }) { Icon(Icons.Rounded.Close, "مسح", tint = Color.White.copy(alpha = 0.7f)) }
                    IconButton(onClick = {
                        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as android.content.ClipboardManager
                        val t = cm.primaryClip?.getItemAt(0)?.coerceToText(context)?.toString().orEmpty()
                        if (t.isNotBlank()) { vm.onlineQuery = t; keyboard?.hide(); vm.searchOnline(t) }
                    }) { Icon(Icons.Rounded.ContentPaste, "لصق", tint = Color.White.copy(alpha = 0.8f)) }
                    IconButton(onClick = { keyboard?.hide(); vm.searchOnline(vm.onlineQuery) }) { Icon(Icons.Rounded.ArrowBack, "بحث", tint = s.primary) }
                }
            }
            // رابط منسوخ + سجل البحث (يتصفّى أثناء الكتابة)
            if (vm.onlineTab != OnlineTab.GOOGLE) {
                clipId?.let { id ->
                    if (vm.onlineQuery.isEmpty()) GlassCategoryPill("📋 رابط منسوخ — اضغط للتحميل", true) { vm.openSheetForId(id); clipId = null }
                }
                val hist = vm.onlineHistory.filter { vm.onlineQuery.isBlank() || it.contains(vm.onlineQuery, true) }
                if (hist.isNotEmpty() && vm.onlineResults.isEmpty() && !vm.onlineLoading) {
                    Row(Modifier.fillMaxWidth().padding(top = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text("آخر عمليات البحث (اضغط مطوّلاً للحذف)", color = Color.White.copy(alpha = 0.6f), fontSize = 12.sp, modifier = Modifier.weight(1f))
                        TextButton(onClick = { vm.clearOnlineHistory() }) { Text("مسح السجل", color = s.primary, fontSize = 12.sp) }
                    }
                    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        hist.forEach { h ->
                            Box(Modifier.pointerInput(h) { detectTapGestures(onLongPress = { vm.removeOnlineHistory(h) }, onTap = { vm.onlineQuery = h; vm.searchOnline(h) }) }) {
                                GlassCategoryPill("🕒 $h", false) { vm.onlineQuery = h; vm.searchOnline(h) }
                            }
                        }
                    }
                }
            }
            Spacer(Modifier.height(8.dp))

            if (vm.onlineTab == OnlineTab.GOOGLE) {
                // متصفح مدمج + زر تحميل عائم عند اكتشاف رابط يوتيوب
                Box(Modifier.weight(1f).fillMaxWidth().clip(RoundedCornerShape(16.dp))) {
                    AndroidView(
                        factory = { ctx ->
                            WebView(ctx).apply {
                                settings.javaScriptEnabled = true
                                settings.domStorageEnabled = true
                                webViewClient = object : WebViewClient() {
                                    override fun doUpdateVisitedHistory(view: WebView?, url: String?, isReload: Boolean) {
                                        vm.webDetectedId = url?.let { YouTubeAudioEngine.parseVideoId(it) }
                                    }
                                    override fun shouldOverrideUrlLoading(view: WebView?, request: WebResourceRequest?): Boolean = false
                                }
                                loadUrl(if (vm.webQuery.isNotBlank()) "https://www.google.com/search?q=" + Uri.encode(vm.webQuery) else "https://www.google.com")
                                web = this
                            }
                        },
                        onRelease = { it.destroy(); web = null },
                        modifier = Modifier.fillMaxSize()
                    )
                    vm.webDetectedId?.let { id ->
                        GlassCard(
                            Modifier.align(Alignment.BottomEnd).padding(16.dp), cornerRadius = 28.dp, fillAlpha = 0.35f, solidBackdrop = true,
                            onClick = { vm.openSheetForId(id) }
                        ) {
                            Row(Modifier.padding(horizontal = 16.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                                Icon(Icons.Rounded.Download, null, tint = s.primary)
                                Spacer(Modifier.width(8.dp))
                                Text("تحميل", color = Color.White, fontWeight = FontWeight.Bold)
                            }
                        }
                    }
                }
            } else when {
                vm.onlineOffline || (!YouTubeAudioEngine.isOnline(context) && vm.onlineResults.isEmpty()) -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.padding(24.dp)) {
                        Icon(Icons.Rounded.WifiOff, null, tint = s.primary, modifier = Modifier.size(64.dp))
                        Spacer(Modifier.height(10.dp))
                        Text("لا يوجد اتصال بالإنترنت", color = Color.White, fontSize = 18.sp, fontWeight = FontWeight.Bold)
                        Text("الأغاني المحمّلة تعمل بدون إنترنت من المكتبة", color = Color.White.copy(alpha = 0.65f), fontSize = 13.sp, textAlign = TextAlign.Center)
                        Spacer(Modifier.height(14.dp))
                        Button(onClick = onGoLibrary, colors = ButtonDefaults.buttonColors(containerColor = s.primary)) { Text("الانتقال للمكتبة الأوفلاين", color = Color.White) }
                        TextButton(onClick = { vm.onlineOffline = false; vm.searchOnline(vm.onlineQuery) }) { Text("إعادة المحاولة", color = s.primary) }
                    }
                }
                vm.onlineLoading -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator(color = s.primary) }
                vm.onlineError != null -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.padding(24.dp)) {
                        Icon(Icons.Rounded.ErrorOutline, null, tint = Color(0xFFFFB347), modifier = Modifier.size(56.dp))
                        Text(vm.onlineError ?: "", color = Color.White, textAlign = TextAlign.Center, modifier = Modifier.padding(top = 8.dp))
                        TextButton(onClick = { vm.searchOnline(vm.onlineQuery) }) { Text("إعادة المحاولة", color = s.primary) }
                    }
                }
                vm.onlineResults.isEmpty() -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.padding(24.dp)) {
                        Icon(Icons.Rounded.Cloud, null, tint = s.primary.copy(alpha = 0.8f), modifier = Modifier.size(64.dp))
                        Text("ابحث في أي شيء: أغاني، فيديوهات، مباريات، أنمي، قنوات", color = Color.White, fontSize = 15.sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center, modifier = Modifier.padding(top = 8.dp))
                        Text("أو الصق رابط يوتيوب لتحميله مباشرة.", color = Color.White.copy(alpha = 0.65f), fontSize = 13.sp, textAlign = TextAlign.Center)
                        Spacer(Modifier.height(12.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            listOf("عمرو دياب", "ملخص مباراة", "Anime OST").forEach { q -> GlassCategoryPill(q, false) { vm.onlineQuery = q; vm.searchOnline(q) } }
                        }
                    }
                }
                else -> {
                    val listState = rememberLazyListState()
                    LaunchedEffect(listState) {
                        snapshotFlow { listState.layoutInfo.visibleItemsInfo.lastOrNull()?.index to listState.layoutInfo.totalItemsCount }
                            .collect { (last, total) -> if (last != null && total > 0 && last >= total - 3) vm.loadMoreOnline() }
                    }
                    LazyColumn(state = listState, verticalArrangement = Arrangement.spacedBy(8.dp), contentPadding = PaddingValues(bottom = 90.dp)) {
                        // شريط الشورتس الأفقي (في تبويب الكل)
                        if (vm.onlineTab == OnlineTab.ALL && vm.onlineShorts.isNotEmpty()) {
                            item(key = "shorts_strip") {
                                Column {
                                    Text("⚡ Shorts", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 15.sp, modifier = Modifier.padding(bottom = 6.dp))
                                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                        items(vm.onlineShorts, key = { "s_" + it.videoId }) { t ->
                                            Box(Modifier.width(104.dp).height(168.dp).clip(RoundedCornerShape(14.dp)).background(Color.White.copy(alpha = 0.08f)).clickable { vm.playOnline(t) }) {
                                                AsyncImage(model = t.thumbnailUrl, contentDescription = t.title, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
                                                Box(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(Color.Transparent, Color.Black.copy(alpha = 0.8f)))))
                                                Text(t.title, color = Color.White, fontSize = 10.sp, maxLines = 3, overflow = TextOverflow.Ellipsis, modifier = Modifier.align(Alignment.BottomStart).padding(6.dp))
                                            }
                                        }
                                    }
                                }
                            }
                        }
                        items(vm.onlineResults, key = { it.videoId }) { t ->
                            OnlineResultCard(vm, t)
                        }
                        item(key = "load_more") {
                            Box(Modifier.fillMaxWidth().padding(8.dp), contentAlignment = Alignment.Center) {
                                when {
                                    vm.onlineLoadingMore -> CircularProgressIndicator(color = s.primary, modifier = Modifier.size(28.dp))
                                    vm.onlineNext != null -> GlassCategoryPill("تحميل المزيد", false) { vm.loadMoreOnline() }
                                    else -> Text("— نهاية النتائج —", color = Color.White.copy(alpha = 0.4f), fontSize = 11.sp)
                                }
                            }
                        }
                    }
                }
            }
        }
        if (vm.dlSheetTrack != null) DownloadSheet(vm)
    }
}

@Composable
private fun OnlineResultCard(vm: SpiderViewModel, t: OnlineTrack) {
    val s = LocalSpider.current
    val kbps = StreamQuality.entries[vm.streamQualityOrd].kbps
    val prog = vm.downloadProgress[t.videoId]
    val done = vm.downloadedIds.contains(t.videoId)
    val playing = vm.onlineIdOf(vm.currentItem) == t.videoId
    var menu by remember { mutableStateOf(false) }
    GlassCard(Modifier.fillMaxWidth(), cornerRadius = 18.dp, fillAlpha = 0.16f, highlight = playing, onClick = { vm.playOnline(t) }) {
        Row(Modifier.padding(10.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(width = 96.dp, height = 64.dp).clip(RoundedCornerShape(12.dp)).background(Color.White.copy(alpha = 0.08f))) {
                AsyncImage(model = t.thumbnailUrl, contentDescription = t.title, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
                Box(Modifier.align(Alignment.BottomEnd).padding(3.dp).clip(RoundedCornerShape(5.dp)).background(Color.Black.copy(alpha = 0.7f)).padding(horizontal = 4.dp, vertical = 1.dp)) {
                    Text(t.durationText, color = Color.White, fontSize = 9.sp)
                }
            }
            Spacer(Modifier.width(10.dp))
            Column(Modifier.weight(1f)) {
                Text(t.title, color = if (playing) s.primary else Color.White, fontWeight = FontWeight.SemiBold, fontSize = 14.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
                Text("${t.channel} • صوت ${approxSizeText(t.durationMs, kbps)}", color = Color.White.copy(alpha = 0.6f), fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            Box(Modifier.size(44.dp), contentAlignment = Alignment.Center) {
                when {
                    prog != null -> Box(Modifier.size(34.dp).clickable { vm.cancelDownload(t.videoId) }, contentAlignment = Alignment.Center) {
                        if (prog <= 0.01f) CircularProgressIndicator(color = s.primary, strokeWidth = 3.dp, modifier = Modifier.size(30.dp))
                        else CircularProgressIndicator(progress = { prog.coerceIn(0.02f, 1f) }, color = s.primary, strokeWidth = 3.dp, modifier = Modifier.size(30.dp))
                        Icon(Icons.Rounded.Close, "إلغاء", tint = Color.White, modifier = Modifier.size(12.dp))
                    }
                    done -> IconButton(onClick = { vm.openDownloadSheet(t) }) { Icon(Icons.Rounded.CheckCircle, "محمّل", tint = Color(0xFF4ADE80), modifier = Modifier.size(28.dp)) }
                    else -> IconButton(onClick = { vm.openDownloadSheet(t) }) { Icon(Icons.Rounded.Download, "تحميل", tint = Color.White, modifier = Modifier.size(26.dp)) }
                }
            }
            Box {
                IconButton(onClick = { menu = true }) { Icon(Icons.Rounded.MoreVert, "المزيد", tint = Color.White.copy(alpha = 0.8f)) }
                DropdownMenu(menu, { menu = false }, containerColor = Color(0xFF1A1E2B)) {
                    DropdownMenuItem(text = { Text("تشغيل التالي", color = Color.White) }, onClick = { menu = false; vm.playOnlineNext(t) })
                    DropdownMenuItem(text = { Text("إضافة لقائمة الانتظار", color = Color.White) }, onClick = { menu = false; vm.queueOnline(t) })
                    DropdownMenuItem(text = { Text("نسخ الرابط", color = Color.White) }, onClick = { menu = false; vm.copyText("https://youtu.be/${t.videoId}", "تم نسخ الرابط") })
                    DropdownMenuItem(text = { Text("مشاركة الرابط", color = Color.White) }, onClick = { menu = false; vm.shareLink(t.videoId) })
                }
            }
        }
    }
}

/** نافذة اختيار الجودة والتنسيق بالأحجام الحقيقية (MB). */
@Composable
private fun DownloadSheet(vm: SpiderViewModel) {
    val s = LocalSpider.current
    val t = vm.dlSheetTrack ?: return
    var more by remember { mutableStateOf(false) }
    val last = remember { vm.prefs.getString("yt_last_fmt", "a") }
    ModalBottomSheet(onDismissRequest = { vm.dlSheetTrack = null }, containerColor = Color(0xFF12151F), contentColor = Color.White) {
        Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 18.dp).padding(bottom = 24.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                AsyncImage(model = t.thumbnailUrl, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.size(width = 84.dp, height = 56.dp).clip(RoundedCornerShape(10.dp)))
                Spacer(Modifier.width(10.dp))
                Column(Modifier.weight(1f)) {
                    Text(t.title, fontWeight = FontWeight.Bold, fontSize = 14.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    Text("${t.channel} • ${t.durationText}", fontSize = 11.sp, color = Color.White.copy(alpha = 0.6f))
                }
                IconButton(onClick = { vm.copyText("https://youtu.be/${t.videoId}", "تم نسخ الرابط") }) { Icon(Icons.Rounded.Link, "نسخ الرابط", tint = s.primary) }
                IconButton(onClick = { vm.shareLink(t.videoId) }) { Icon(Icons.Rounded.Share, "مشاركة", tint = s.primary) }
            }
            val opts = vm.dlOptions
            when {
                vm.dlOptionsLoading -> Box(Modifier.fillMaxWidth().padding(24.dp), contentAlignment = Alignment.Center) { CircularProgressIndicator(color = s.primary) }
                opts == null -> Text("تعذر جلب الصيغ المتاحة. حاول لاحقاً.", color = Color(0xFFFFB347))
                else -> {
                    @Composable
                    fun Row3(o: DlOption) {
                        Row(
                            Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(Color.White.copy(alpha = 0.06f)).clickable { vm.downloadWithOption(o) }.padding(horizontal = 14.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(if (o.isVideo) Icons.Rounded.Movie else Icons.Rounded.MusicNote, null, tint = s.primary, modifier = Modifier.size(22.dp))
                            Spacer(Modifier.width(10.dp))
                            Text(o.label, modifier = Modifier.weight(1f), fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
                            Text(o.sizeText, color = s.primary, fontWeight = FontWeight.Bold, fontSize = 13.sp)
                        }
                    }
                    if (vm.downloadedIds.contains(t.videoId)) Text("⚠️ سبق تحميل هذا المقطع — التحميل مرة أخرى ينشئ نسخة جديدة", color = Color(0xFFFFB347), fontSize = 11.sp)
                    Text(if (last == "a") "🎵 الموسيقى ⭐" else "🎵 الموسيقى", fontWeight = FontWeight.Bold, color = s.primary)
                    (if (more) opts.allAudio else opts.quickAudio).forEach { Row3(it) }
                    if (opts.quickAudio.isEmpty() && !more) Text("لا توجد صيغ صوت متاحة", color = Color.White.copy(alpha = 0.5f), fontSize = 12.sp)
                    Text(if (last == "v") "🎬 الفيديو ⭐" else "🎬 الفيديو", fontWeight = FontWeight.Bold, color = s.primary, modifier = Modifier.padding(top = 4.dp))
                    (if (more) opts.allVideo.reversed() else opts.quickVideo).forEach { Row3(it) }
                    if (opts.quickVideo.isEmpty() && !more) Text("لا توجد صيغ فيديو متاحة (قد تتطلب 720p/480p)", color = Color.White.copy(alpha = 0.5f), fontSize = 12.sp)
                    Text(
                        if (more) "إخفاء التنسيقات الإضافية ‹" else "المزيد من التنسيقات ›",
                        color = s.primary, fontWeight = FontWeight.Bold, modifier = Modifier.clickable { more = !more }.padding(vertical = 8.dp)
                    )
                    Text("الفيديوهات عالية الجودة تُدمج تلقائياً مع الصوت في ملف MP4 واحد.", color = Color.White.copy(alpha = 0.5f), fontSize = 11.sp)
                }
            }
        }
    }
}

// ───────────────────────── شورتس: خلاصة عمودية على طريقة تيك توك ─────────────────────────

/**
 * فيديوهات الجوال الطولية تُعرض في صفحة تمرير عمودي: اسحب للتالي، اضغط للإيقاف، نقرتان للإعجاب (المفضلة).
 * يعتمد على المشغل الرئيسي (قائمة الشورتس) مع تكرار المقطع الواحد.
 */
@kotlin.OptIn(androidx.media3.common.util.UnstableApi::class)
@Composable
fun ShortsScreen(
    items: List<MediaItemModel>,
    exoPlayer: ExoPlayer,
    isPlaying: Boolean,
    currentPos: Long,
    duration: Long,
    favorites: Set<String>,
    onFav: (MediaItemModel) -> Unit,
    onQueue: () -> Unit = {},
    onShare: (MediaItemModel) -> Unit = {},
    onClose: () -> Unit
) {
    val s = LocalSpider.current
    val haptic = rememberHaptic()
    var autoNext by remember { mutableStateOf(false) }
    var speedIdx by remember { mutableIntStateOf(0) }
    val pager = rememberPagerState(
        initialPage = exoPlayer.currentMediaItemIndex.coerceIn(0, (items.size - 1).coerceAtLeast(0)),
        pageCount = { items.size }
    )
    var muted by remember { mutableStateOf(false) }
    var heartPulse by remember { mutableIntStateOf(0) }
    LaunchedEffect(pager.settledPage) {
        if (exoPlayer.currentMediaItemIndex != pager.settledPage && pager.settledPage < exoPlayer.mediaItemCount) {
            exoPlayer.seekTo(pager.settledPage, 0L)
        }
        exoPlayer.play()
    }
    LaunchedEffect(muted) { exoPlayer.volume = if (muted) 0f else 1f }
    LaunchedEffect(speedIdx) { exoPlayer.setPlaybackSpeed(listOf(1f, 1.5f, 2f)[speedIdx]) }
    // مشاهدة تلقائية للتالي عند انتهاء المقطع
    LaunchedEffect(currentPos) {
        if (autoNext && duration > 1500 && currentPos >= duration - 350 && pager.settledPage < items.size - 1) pager.animateScrollToPage(pager.settledPage + 1)
    }
    DisposableEffect(Unit) { onDispose { exoPlayer.setPlaybackSpeed(1f) } }
    DisposableEffect(Unit) { onDispose { exoPlayer.volume = 1f } }

    Box(Modifier.fillMaxSize().background(Color.Black)) {
        VerticalPager(state = pager, modifier = Modifier.fillMaxSize()) { page ->
            val m = items[page]
            val active = page == pager.settledPage
            Box(
                Modifier.fillMaxSize().pointerInput(page) {
                    detectTapGestures(
                        onTap = { if (exoPlayer.isPlaying) exoPlayer.pause() else exoPlayer.play() },
                        onDoubleTap = { if (!favorites.contains(m.uniqueKey)) onFav(m); heartPulse++; haptic() }
                    )
                }
            ) {
                if (active) {
                    AndroidView(
                        factory = { ctx ->
                            (LayoutInflater.from(ctx).inflate(R.layout.player_texture_view, null, false) as PlayerView).apply {
                                player = exoPlayer; useController = false
                                resizeMode = AspectRatioFrameLayout.RESIZE_MODE_ZOOM
                            }
                        },
                        update = { it.player = exoPlayer },
                        onRelease = { it.player = null },
                        modifier = Modifier.fillMaxSize()
                    )
                } else {
                    MediaThumbnailBox(m, Modifier.fillMaxSize(), 0, 512)
                }
                Box(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(Color.Black.copy(alpha = 0.35f), Color.Transparent, Color.Transparent, Color.Black.copy(alpha = 0.7f)))))
                if (active && heartPulse > 0) {
                    val hp by animateFloatAsState(if (heartPulse % 2 == 1) 1f else 0.999f, tween(450), label = "heart")
                    Icon(Icons.Rounded.Favorite, null, tint = s.primary.copy(alpha = if (hp > 0.9995f) 0.85f else 0.0f), modifier = Modifier.align(Alignment.Center).size(110.dp))
                }
                if (active && !isPlaying) {
                    Icon(Icons.Rounded.PlayArrow, null, tint = Color.White.copy(alpha = 0.85f), modifier = Modifier.align(Alignment.Center).size(84.dp))
                }
                // معلومات المقطع
                Column(Modifier.align(Alignment.BottomStart).navigationBarsPadding().padding(start = 16.dp, end = 84.dp, bottom = 26.dp)) {
                    Text(m.title, color = Color.White, fontWeight = FontWeight.Bold, fontSize = 16.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    Text("${m.folderName} • ${formatDuration(m.durationMs)}", color = Color.White.copy(alpha = 0.75f), fontSize = 12.sp, maxLines = 1)
                }
                // أزرار جانبية
                Column(
                    Modifier.align(Alignment.BottomEnd).navigationBarsPadding().padding(end = 10.dp, bottom = 40.dp),
                    horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    val fav = favorites.contains(m.uniqueKey)
                    Box(Modifier.size(50.dp).clip(CircleShape).background(Color.Black.copy(alpha = 0.35f)).clickable { onFav(m); haptic() }, contentAlignment = Alignment.Center) {
                        Icon(if (fav) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder, "إعجاب", tint = if (fav) s.primary else Color.White, modifier = Modifier.size(28.dp))
                    }
                    Box(Modifier.size(50.dp).clip(CircleShape).background(Color.Black.copy(alpha = 0.35f)).clickable { onQueue() }, contentAlignment = Alignment.Center) {
                        Icon(Icons.Rounded.QueueMusic, "قائمة الشورتس", tint = Color.White, modifier = Modifier.size(26.dp))
                    }
                    Box(Modifier.size(50.dp).clip(CircleShape).background(Color.Black.copy(alpha = 0.35f)).clickable { onShare(m) }, contentAlignment = Alignment.Center) {
                        Icon(Icons.Rounded.Share, "مشاركة", tint = Color.White, modifier = Modifier.size(24.dp))
                    }
                    Box(Modifier.size(50.dp).clip(CircleShape).background(Color.Black.copy(alpha = 0.35f)).clickable { speedIdx = (speedIdx + 1) % 3 }, contentAlignment = Alignment.Center) {
                        Text(listOf("1x", "1.5x", "2x")[speedIdx], color = Color.White, fontWeight = FontWeight.Bold, fontSize = 13.sp)
                    }
                    Box(Modifier.size(50.dp).clip(CircleShape).background(Color.Black.copy(alpha = 0.35f)).clickable { autoNext = !autoNext }, contentAlignment = Alignment.Center) {
                        Icon(Icons.Rounded.SkipNext, "تشغيل تلقائي للتالي", tint = if (autoNext) s.primary else Color.White, modifier = Modifier.size(26.dp))
                    }
                    Box(Modifier.size(50.dp).clip(CircleShape).background(Color.Black.copy(alpha = 0.35f)).clickable { muted = !muted }, contentAlignment = Alignment.Center) {
                        Icon(if (muted) Icons.Rounded.VolumeOff else Icons.Rounded.VolumeUp, "الصوت", tint = Color.White, modifier = Modifier.size(26.dp))
                    }
                }
            }
        }
        // شريط علوي + تقدم
        Row(Modifier.fillMaxWidth().statusBarsPadding().padding(horizontal = 8.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onClose) { Icon(Icons.Rounded.KeyboardArrowDown, "رجوع", tint = Color.White, modifier = Modifier.size(32.dp)) }
            Text("شورتس", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 18.sp, modifier = Modifier.weight(1f))
            Text("${pager.settledPage + 1}/${items.size}", color = Color.White.copy(alpha = 0.7f), fontSize = 12.sp, modifier = Modifier.padding(end = 10.dp))
        }
        Box(Modifier.align(Alignment.BottomCenter).fillMaxWidth().navigationBarsPadding().height(3.dp).background(Color.White.copy(alpha = 0.18f))) {
            Box(Modifier.fillMaxWidth((currentPos.toFloat() / duration.coerceAtLeast(1L)).coerceIn(0f, 1f)).fillMaxHeight().background(s.primary))
        }
    }
}
