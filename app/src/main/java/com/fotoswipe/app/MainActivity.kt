package com.fotoswipe.app

import android.Manifest
import android.app.Activity
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.provider.MediaStore
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.VectorConverter
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.viewmodel.compose.viewModel
import coil.Coil
import coil.ImageLoader
import coil.compose.AsyncImage
import coil.decode.VideoFrameDecoder
import coil.request.ImageRequest
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.abs

private val Bg = Color(0xFF0E0E12)
private val CardBg = Color(0xFF1A1A22)
private val Accent = Color(0xFFFF4D6D)
private val KeepGreen = Color(0xFF2ECC71)
private val DeleteRed = Color(0xFFFF4D4D)
private val UndoYellow = Color(0xFFFFC107)
private val Muted = Color(0xFF9A9AA8)

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        // Coil con soporte para miniaturas de video
        Coil.setImageLoader(
            ImageLoader.Builder(this)
                .components { add(VideoFrameDecoder.Factory()) }
                .crossfade(true)
                .build()
        )
        setContent {
            MaterialTheme(
                colorScheme = darkColorScheme(primary = Accent, background = Bg, surface = CardBg)
            ) { App() }
        }
    }
}

// ---------- Permisos ----------

private fun requiredPermissions(): Array<String> = when {
    Build.VERSION.SDK_INT >= 34 -> arrayOf(
        Manifest.permission.READ_MEDIA_IMAGES,
        Manifest.permission.READ_MEDIA_VIDEO,
        Manifest.permission.READ_MEDIA_VISUAL_USER_SELECTED,
    )
    Build.VERSION.SDK_INT >= 33 -> arrayOf(
        Manifest.permission.READ_MEDIA_IMAGES,
        Manifest.permission.READ_MEDIA_VIDEO,
    )
    else -> arrayOf(Manifest.permission.READ_EXTERNAL_STORAGE)
}

private fun hasPermission(ctx: Context): Boolean = requiredPermissions().any {
    ContextCompat.checkSelfPermission(ctx, it) == PackageManager.PERMISSION_GRANTED
}

// ---------- App ----------

@Composable
fun App(vm: PhotoViewModel = viewModel()) {
    val ctx = LocalContext.current
    var granted by remember { mutableStateOf(hasPermission(ctx)) }
    val permLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { granted = hasPermission(ctx) }

    LaunchedEffect(granted) { if (granted) vm.load() }

    // Recarga al volver a la app (por si tomaste fotos nuevas)
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner, granted) {
        var first = true
        val obs = LifecycleEventObserver { _, e ->
            if (e == Lifecycle.Event.ON_RESUME) {
                if (!first && granted && vm.screen == Screen.Home) vm.load()
                first = false
            }
        }
        lifecycleOwner.lifecycle.addObserver(obs)
        onDispose { lifecycleOwner.lifecycle.removeObserver(obs) }
    }

    Surface(Modifier.fillMaxSize(), color = Bg) {
        if (!granted) {
            PermissionScreen { permLauncher.launch(requiredPermissions()) }
        } else when (vm.screen) {
            Screen.Home -> HomeScreen(vm)
            Screen.Swipe -> SwipeScreen(vm)
            Screen.Trash -> TrashScreen(vm)
        }
    }
}

@Composable
private fun PermissionScreen(onRequest: () -> Unit) {
    Column(
        Modifier.fillMaxSize().systemBarsPadding().padding(32.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text("📸", fontSize = 64.sp)
        Spacer(Modifier.height(16.dp))
        Text("FotoSwipe", fontSize = 34.sp, fontWeight = FontWeight.Black, color = Color.White)
        Spacer(Modifier.height(12.dp))
        Text(
            "Limpia tu galería como en Tinder:\n← izquierda para borrar, derecha para conservar →",
            color = Muted, textAlign = TextAlign.Center, fontSize = 16.sp,
        )
        Spacer(Modifier.height(32.dp))
        Button(
            onClick = onRequest,
            colors = ButtonDefaults.buttonColors(containerColor = Accent),
            modifier = Modifier.fillMaxWidth().height(56.dp),
        ) { Text("Dar acceso a mis fotos y videos", fontSize = 16.sp, fontWeight = FontWeight.Bold) }
        Spacer(Modifier.height(12.dp))
        Text("Nada se borra sin tu confirmación final.", color = Muted, fontSize = 13.sp)
    }
}

// ---------- Inicio con categorías ----------

private val CategoryGradients = listOf(
    listOf(Color(0xFF2F6BFF), Color(0xFF6FB1FC)),   // Aleatorio
    listOf(Color(0xFF7B2FF7), Color(0xFFC86DD7)),   // Fotos
    listOf(Color(0xFFE52D27), Color(0xFFF09A57)),   // Videos
    listOf(Color(0xFF11998E), Color(0xFF38EF7D)),   // Capturas
)
private val CategoryEmoji = listOf("🔀", "🖼️", "🎬", "📱")

private val BandColors = listOf(
    Color(0xFF5B8DEF), Color(0xFFE53935), Color(0xFF43D17A), Color(0xFFFFD600),
    Color(0xFFF48FB1), Color(0xFF00897B), Color(0xFFFF7043), Color(0xFF7E57C2),
    Color(0xFF26C6DA), Color(0xFF1E3A5F),
)

@Composable
private fun HomeScreen(vm: PhotoViewModel) {
    var tab by rememberSaveable { mutableStateOf(0) } // 0 = meses, 1 = carpetas

    Column(Modifier.fillMaxSize().systemBarsPadding()) {
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f)) {
                Text("FotoSwipe", fontSize = 32.sp, fontWeight = FontWeight.Black, color = Accent)
                if (vm.freedBytes > 0) {
                    Text("Has liberado ${formatSize(vm.freedBytes)}", color = KeepGreen, fontSize = 13.sp)
                }
            }
            if (vm.trash.isNotEmpty()) {
                Row(
                    Modifier
                        .clip(RoundedCornerShape(50))
                        .background(DeleteRed.copy(alpha = 0.18f))
                        .clickable { vm.openTrash(Screen.Home) }
                        .padding(horizontal = 14.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(Icons.Default.Delete, null, tint = DeleteRed, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("${vm.trash.size}", color = Color.White, fontWeight = FontWeight.Bold)
                }
            }
        }

        if (vm.loading) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                CircularProgressIndicator(color = Accent)
            }
            return@Column
        }

        LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 24.dp)) {
            itemsIndexed(vm.categories, key = { _, g -> "cat-${g.filter.title}" }) { i, g ->
                Band(
                    group = g,
                    brush = Brush.horizontalGradient(CategoryGradients[i]),
                    textColor = Color.White,
                    emoji = CategoryEmoji[i],
                    titleSize = 40,
                    lowercase = true,
                ) { vm.open(g.filter) }
            }

            item(key = "tabs") {
                Row(
                    Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 18.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    TabPill("Por mes", tab == 0) { tab = 0 }
                    TabPill("Por carpeta", tab == 1) { tab = 1 }
                }
            }

            val groups = if (tab == 0) vm.months else vm.folders
            itemsIndexed(groups, key = { _, g -> "${tab}-${g.filter.title}" }) { i, g ->
                val c = BandColors[i % BandColors.size]
                Band(
                    group = g,
                    brush = Brush.horizontalGradient(listOf(c, c)),
                    textColor = if (c.luminance() > 0.5f) Color.Black else Color.White,
                    emoji = null,
                    titleSize = if (tab == 0) 44 else 28,
                    lowercase = false,
                ) { vm.open(g.filter) }
            }
        }
    }
}

@Composable
private fun TabPill(text: String, selected: Boolean, onClick: () -> Unit) {
    Text(
        text,
        color = if (selected) Color.Black else Color.White,
        fontWeight = FontWeight.Bold,
        modifier = Modifier
            .clip(RoundedCornerShape(50))
            .background(if (selected) Color.White else CardBg)
            .clickable(onClick = onClick)
            .padding(horizontal = 18.dp, vertical = 10.dp),
    )
}

@Composable
private fun Band(
    group: Group,
    brush: Brush,
    textColor: Color,
    emoji: String?,
    titleSize: Int,
    lowercase: Boolean,
    onClick: () -> Unit,
) {
    val done = group.pending == 0 && group.total > 0
    Box(
        Modifier
            .fillMaxWidth()
            .height(108.dp)
            .background(brush)
            .clickable(enabled = group.total > 0, onClick = onClick)
            .padding(horizontal = 24.dp),
    ) {
        Column(Modifier.align(Alignment.CenterStart).padding(end = if (emoji != null) 48.dp else 0.dp)) {
            Text(
                if (lowercase) group.filter.title.lowercase() else group.filter.title.uppercase(),
                color = textColor,
                fontSize = titleSize.sp,
                fontWeight = FontWeight.Black,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                when {
                    group.total == 0 -> "Vacío"
                    done -> "✓ Todo revisado · ${group.total} elementos"
                    else -> "${group.pending} por revisar · ${formatSize(group.pendingBytes)}"
                },
                color = textColor.copy(alpha = 0.85f),
                fontSize = 14.sp,
                fontWeight = FontWeight.SemiBold,
            )
        }
        if (emoji != null) {
            Text(emoji, fontSize = 30.sp, modifier = Modifier.align(Alignment.CenterEnd))
        }
        // Barra de progreso: cuánto llevas revisado
        if (group.total > 0) {
            val progress = 1f - group.pending.toFloat() / group.total
            Box(
                Modifier
                    .align(Alignment.BottomStart)
                    .padding(bottom = 8.dp)
                    .fillMaxWidth(progress)
                    .height(4.dp)
                    .clip(RoundedCornerShape(2.dp))
                    .background(textColor.copy(alpha = 0.6f))
            )
        }
    }
}

// ---------- Pantalla de deslizar ----------

@Composable
private fun SwipeScreen(vm: PhotoViewModel) {
    BackHandler { vm.screen = Screen.Home }
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val density = LocalDensity.current
    val screenW = with(density) { LocalConfiguration.current.screenWidthDp.dp.toPx() }
    val threshold = screenW * 0.3f

    val top = vm.queue.firstOrNull()
    val offset = remember(top?.id) { Animatable(Offset.Zero, Offset.VectorConverter) }
    var busy by remember { mutableStateOf(false) }

    fun fling(delete: Boolean) {
        if (top == null || busy) return
        busy = true
        scope.launch {
            try {
                offset.animateTo(
                    Offset(if (delete) -screenW * 1.6f else screenW * 1.6f, offset.value.y + 120f),
                    tween(260),
                )
            } catch (_: CancellationException) {
            }
            vm.swipe(delete)
            busy = false
        }
    }

    Column(Modifier.fillMaxSize().systemBarsPadding().padding(horizontal = 16.dp)) {
        Row(Modifier.fillMaxWidth().padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = { vm.screen = Screen.Home }) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, "Volver", tint = Color.White)
            }
            Text(
                vm.filter.title,
                fontSize = 22.sp, fontWeight = FontWeight.Black, color = Color.White,
                maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f),
            )
            Text("${vm.queue.size} por revisar", color = Muted, fontSize = 14.sp)
        }

        if (vm.trash.isNotEmpty()) {
            Row(
                Modifier
                    .fillMaxWidth()
                    .padding(bottom = 10.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .background(DeleteRed.copy(alpha = 0.15f))
                    .clickable { vm.openTrash(Screen.Swipe) }
                    .padding(horizontal = 14.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(Icons.Default.Delete, null, tint = DeleteRed, modifier = Modifier.size(20.dp))
                Spacer(Modifier.width(8.dp))
                Text(
                    "${vm.trash.size} en la papelera · ${formatSize(vm.trashBytes)}",
                    color = Color.White, fontSize = 14.sp, modifier = Modifier.weight(1f),
                )
                Text("Revisar ›", color = DeleteRed, fontWeight = FontWeight.Bold, fontSize = 14.sp)
            }
        }

        Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
            if (top == null) {
                EmptyState(vm)
            } else {
                val next = vm.queue.getOrNull(1)
                if (next != null) key(next.id) {
                    PhotoCard(
                        photo = next,
                        modifier = Modifier.graphicsLayer {
                            val p = (abs(offset.value.x) / threshold).coerceIn(0f, 1f)
                            val s = 0.92f + 0.08f * p
                            scaleX = s; scaleY = s
                        },
                    )
                }
                key(top.id) {
                    PhotoCard(
                        photo = top,
                        dragX = { offset.value.x },
                        threshold = threshold,
                        modifier = Modifier
                            .graphicsLayer {
                                translationX = offset.value.x
                                translationY = offset.value.y
                                rotationZ = offset.value.x / 30f
                            }
                            .pointerInput(top.id) {
                                detectTapGestures(onTap = { openExternal(ctx, top) })
                            }
                            .pointerInput(top.id) {
                                detectDragGestures(
                                    onDragEnd = {
                                        if (busy) return@detectDragGestures
                                        val x = offset.value.x
                                        when {
                                            x < -threshold -> fling(delete = true)
                                            x > threshold -> fling(delete = false)
                                            else -> scope.launch {
                                                offset.animateTo(
                                                    Offset.Zero,
                                                    spring(dampingRatio = 0.6f, stiffness = Spring.StiffnessMedium),
                                                )
                                            }
                                        }
                                    },
                                    onDragCancel = { if (!busy) scope.launch { offset.animateTo(Offset.Zero) } },
                                    onDrag = { change, amount ->
                                        if (busy) return@detectDragGestures
                                        change.consume()
                                        scope.launch { offset.snapTo(offset.value + amount) }
                                    },
                                )
                            },
                    )
                }
            }
        }

        Row(
            Modifier.fillMaxWidth().padding(vertical = 18.dp),
            horizontalArrangement = Arrangement.SpaceEvenly,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            RoundButton(Icons.Default.Refresh, "Deshacer", 52.dp, UndoYellow, vm.canUndo && !busy) { vm.undo() }
            RoundButton(Icons.Default.Close, "Borrar", 72.dp, DeleteRed, top != null) { fling(delete = true) }
            RoundButton(Icons.Default.Favorite, "Conservar", 72.dp, KeepGreen, top != null) { fling(delete = false) }
            RoundButton(Icons.Default.Delete, "Papelera", 52.dp, Color.White, vm.trash.isNotEmpty()) {
                vm.openTrash(Screen.Swipe)
            }
        }
    }
}

private fun openExternal(ctx: Context, p: Photo) {
    val intent = Intent(Intent.ACTION_VIEW)
        .setDataAndType(p.uri, p.mime)
        .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    runCatching { ctx.startActivity(intent) }
}

@Composable
private fun PhotoCard(
    photo: Photo,
    modifier: Modifier = Modifier,
    dragX: () -> Float = { 0f },
    threshold: Float = 1f,
) {
    Box(
        modifier
            .fillMaxSize()
            .shadow(12.dp, RoundedCornerShape(24.dp))
            .clip(RoundedCornerShape(24.dp))
            .background(CardBg)
    ) {
        AsyncImage(
            model = ImageRequest.Builder(LocalContext.current).data(photo.uri).crossfade(true).build(),
            contentDescription = photo.name,
            contentScale = ContentScale.Crop,
            modifier = Modifier.fillMaxSize(),
        )
        if (photo.isVideo) {
            Box(
                Modifier
                    .align(Alignment.Center)
                    .size(72.dp)
                    .clip(CircleShape)
                    .background(Color.Black.copy(alpha = 0.45f)),
                contentAlignment = Alignment.Center,
            ) {
                Icon(Icons.Default.PlayArrow, "Reproducir", tint = Color.White, modifier = Modifier.size(44.dp))
            }
        }
        Box(
            Modifier
                .align(Alignment.BottomStart)
                .fillMaxWidth()
                .background(Brush.verticalGradient(listOf(Color.Transparent, Color.Black.copy(alpha = 0.8f))))
                .padding(20.dp)
        ) {
            Column {
                Text(formatDate(photo.dateTaken), color = Color.White, fontSize = 22.sp, fontWeight = FontWeight.Bold)
                val extra = if (photo.isVideo) "🎬 ${formatDuration(photo.durationMs)} · " else ""
                Text(
                    "$extra${formatSize(photo.size)} · ${photo.bucket}",
                    color = Color.White.copy(alpha = 0.75f), fontSize = 14.sp,
                    maxLines = 1, overflow = TextOverflow.Ellipsis,
                )
                Text("Toca para ver en grande", color = Color.White.copy(alpha = 0.45f), fontSize = 12.sp)
            }
        }
        val x = dragX()
        Stamp("CONSERVAR", KeepGreen, (x / threshold).coerceIn(0f, 1f), -15f, Modifier.align(Alignment.TopStart))
        Stamp("BORRAR", DeleteRed, (-x / threshold).coerceIn(0f, 1f), 15f, Modifier.align(Alignment.TopEnd))
    }
}

@Composable
private fun Stamp(text: String, color: Color, alpha: Float, rotation: Float, modifier: Modifier) {
    if (alpha <= 0f) return
    Text(
        text,
        color = color,
        fontSize = 30.sp,
        fontWeight = FontWeight.Black,
        modifier = modifier
            .padding(28.dp)
            .graphicsLayer { this.alpha = alpha; rotationZ = rotation }
            .border(4.dp, color, RoundedCornerShape(10.dp))
            .padding(horizontal = 12.dp, vertical = 4.dp),
    )
}

@Composable
private fun RoundButton(
    icon: ImageVector,
    label: String,
    size: Dp,
    tint: Color,
    enabled: Boolean,
    onClick: () -> Unit,
) {
    Box(
        Modifier
            .size(size)
            .shadow(8.dp, CircleShape)
            .clip(CircleShape)
            .background(CardBg)
            .clickable(enabled = enabled, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            icon, contentDescription = label,
            tint = if (enabled) tint else tint.copy(alpha = 0.25f),
            modifier = Modifier.size(size * 0.45f),
        )
    }
}

@Composable
private fun EmptyState(vm: PhotoViewModel) {
    Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.padding(24.dp)) {
        Text("🎉", fontSize = 64.sp)
        Spacer(Modifier.height(12.dp))
        Text(
            "¡Terminaste ${vm.filter.title}!",
            color = Color.White, fontSize = 22.sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center,
        )
        Spacer(Modifier.height(20.dp))
        if (vm.trash.isNotEmpty()) {
            Button(
                onClick = { vm.openTrash(Screen.Swipe) },
                colors = ButtonDefaults.buttonColors(containerColor = DeleteRed),
            ) { Text("Revisar papelera (${vm.trash.size})") }
            Spacer(Modifier.height(8.dp))
        }
        Button(
            onClick = { vm.screen = Screen.Home },
            colors = ButtonDefaults.buttonColors(containerColor = CardBg),
        ) { Text("Elegir otra categoría", color = Color.White) }
        Spacer(Modifier.height(8.dp))
        TextButton(onClick = { vm.resetCurrent() }) {
            Text("Volver a revisar esta categoría", color = Accent)
        }
    }
}

// ---------- Papelera ----------

@Composable
private fun TrashScreen(vm: PhotoViewModel) {
    val goBack = { vm.screen = vm.trashReturn }
    BackHandler(onBack = goBack)
    val ctx = LocalContext.current
    val deleteLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.StartIntentSenderForResult()
    ) { result ->
        if (result.resultCode == Activity.RESULT_OK) {
            vm.onDeleted()
            goBack()
        }
    }

    Column(Modifier.fillMaxSize().systemBarsPadding().padding(16.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = goBack) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, "Volver", tint = Color.White)
            }
            Column {
                Text("Papelera", color = Color.White, fontSize = 24.sp, fontWeight = FontWeight.Bold)
                Text("${vm.trash.size} elementos · ${formatSize(vm.trashBytes)}", color = Muted, fontSize = 14.sp)
            }
        }
        Spacer(Modifier.height(8.dp))
        Text("Toca una foto para rescatarla.", color = Muted, fontSize = 13.sp)
        Spacer(Modifier.height(12.dp))

        if (vm.trash.isEmpty()) {
            Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                Text("La papelera está vacía", color = Muted)
            }
        } else {
            LazyVerticalGrid(
                columns = GridCells.Fixed(3),
                modifier = Modifier.weight(1f),
                horizontalArrangement = Arrangement.spacedBy(4.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                items(vm.trash, key = { it.id }) { photo ->
                    Box(
                        Modifier
                            .aspectRatio(1f)
                            .clip(RoundedCornerShape(8.dp))
                            .background(CardBg)
                            .clickable { vm.restore(photo) }
                    ) {
                        AsyncImage(
                            model = ImageRequest.Builder(ctx).data(photo.uri).crossfade(true).build(),
                            contentDescription = photo.name,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxSize(),
                        )
                        if (photo.isVideo) {
                            Icon(
                                Icons.Default.PlayArrow, null, tint = Color.White,
                                modifier = Modifier.align(Alignment.Center).size(32.dp),
                            )
                        }
                    }
                }
            }
        }

        Spacer(Modifier.height(12.dp))
        Button(
            onClick = {
                val request = MediaStore.createDeleteRequest(ctx.contentResolver, vm.trash.map { it.uri })
                deleteLauncher.launch(IntentSenderRequest.Builder(request.intentSender).build())
            },
            enabled = vm.trash.isNotEmpty(),
            colors = ButtonDefaults.buttonColors(containerColor = DeleteRed),
            modifier = Modifier.fillMaxWidth().height(56.dp),
        ) {
            Icon(Icons.Default.Delete, null)
            Spacer(Modifier.width(8.dp))
            Text("Borrar ${vm.trash.size} elementos", fontSize = 16.sp, fontWeight = FontWeight.Bold)
        }
    }
}

// ---------- Utilidades ----------

private fun formatSize(bytes: Long): String = when {
    bytes >= 1L shl 30 -> String.format(Locale.US, "%.1f GB", bytes / 1073741824.0)
    bytes >= 1L shl 20 -> String.format(Locale.US, "%.1f MB", bytes / 1048576.0)
    else -> "${bytes / 1024} KB"
}

private fun formatDuration(ms: Long): String {
    val s = ms / 1000
    return "%d:%02d".format(s / 60, s % 60)
}

private val dateFormat = SimpleDateFormat("d 'de' MMMM 'de' yyyy", Locale.forLanguageTag("es"))

private fun formatDate(ms: Long): String = dateFormat.format(Date(ms))
