package com.fotoswipe.app

import android.Manifest
import android.app.Activity
import android.content.Context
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
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Favorite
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
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.lifecycle.viewmodel.compose.viewModel
import coil.compose.AsyncImage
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
        setContent {
            MaterialTheme(
                colorScheme = darkColorScheme(
                    primary = Accent,
                    background = Bg,
                    surface = CardBg,
                )
            ) {
                App()
            }
        }
    }
}

// ---------- Permisos ----------

private fun requiredPermissions(): Array<String> = when {
    Build.VERSION.SDK_INT >= 34 -> arrayOf(
        Manifest.permission.READ_MEDIA_IMAGES,
        Manifest.permission.READ_MEDIA_VISUAL_USER_SELECTED,
    )
    Build.VERSION.SDK_INT >= 33 -> arrayOf(Manifest.permission.READ_MEDIA_IMAGES)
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

    Surface(Modifier.fillMaxSize(), color = Bg) {
        if (!granted) {
            PermissionScreen { permLauncher.launch(requiredPermissions()) }
        } else {
            var showTrash by rememberSaveable { mutableStateOf(false) }
            if (showTrash) TrashScreen(vm) { showTrash = false }
            else SwipeScreen(vm) { showTrash = true }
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
        ) { Text("Dar acceso a mis fotos", fontSize = 16.sp, fontWeight = FontWeight.Bold) }
        Spacer(Modifier.height(12.dp))
        Text(
            "Nada se borra sin tu confirmación final.",
            color = Muted, fontSize = 13.sp,
        )
    }
}

// ---------- Pantalla de deslizar ----------

@Composable
private fun SwipeScreen(vm: PhotoViewModel, onOpenTrash: () -> Unit) {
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
        // Barra superior
        Row(Modifier.fillMaxWidth().padding(vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            Text("FotoSwipe", fontSize = 26.sp, fontWeight = FontWeight.Black, color = Accent)
            Spacer(Modifier.weight(1f))
            Column(horizontalAlignment = Alignment.End) {
                if (!vm.loading) Text("${vm.queue.size} por revisar", color = Color.White, fontSize = 14.sp)
                if (vm.freedBytes > 0) Text("Liberado: ${formatSize(vm.freedBytes)}", color = KeepGreen, fontSize = 12.sp)
            }
        }

        // Aviso de papelera
        if (vm.trash.isNotEmpty()) {
            Row(
                Modifier
                    .fillMaxWidth()
                    .padding(bottom = 10.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .background(DeleteRed.copy(alpha = 0.15f))
                    .clickable(onClick = onOpenTrash)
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

        // Pila de cartas
        Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
            when {
                vm.loading -> CircularProgressIndicator(color = Accent)
                top == null -> EmptyState(vm, onOpenTrash)
                else -> {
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
        }

        // Botones
        Row(
            Modifier.fillMaxWidth().padding(vertical = 18.dp),
            horizontalArrangement = Arrangement.SpaceEvenly,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            RoundButton(Icons.Default.Refresh, "Deshacer", 52.dp, UndoYellow, vm.canUndo && !busy) { vm.undo() }
            RoundButton(Icons.Default.Close, "Borrar", 72.dp, DeleteRed, top != null) { fling(delete = true) }
            RoundButton(Icons.Default.Favorite, "Conservar", 72.dp, KeepGreen, top != null) { fling(delete = false) }
            RoundButton(Icons.Default.Delete, "Papelera", 52.dp, Color.White, vm.trash.isNotEmpty(), onOpenTrash)
        }
    }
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
        Box(
            Modifier
                .align(Alignment.BottomStart)
                .fillMaxWidth()
                .background(Brush.verticalGradient(listOf(Color.Transparent, Color.Black.copy(alpha = 0.8f))))
                .padding(20.dp)
        ) {
            Column {
                Text(formatDate(photo.dateTaken), color = Color.White, fontSize = 22.sp, fontWeight = FontWeight.Bold)
                Text(
                    "${formatSize(photo.size)} · ${photo.name}",
                    color = Color.White.copy(alpha = 0.75f), fontSize = 14.sp,
                    maxLines = 1, overflow = TextOverflow.Ellipsis,
                )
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
private fun EmptyState(vm: PhotoViewModel, onOpenTrash: () -> Unit) {
    Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.padding(24.dp)) {
        Text(if (vm.trash.isEmpty()) "🎉" else "🗑️", fontSize = 64.sp)
        Spacer(Modifier.height(12.dp))
        Text(
            "¡Revisaste todas tus fotos!",
            color = Color.White, fontSize = 22.sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center,
        )
        Spacer(Modifier.height(8.dp))
        if (vm.trash.isNotEmpty()) {
            Text(
                "Tienes ${vm.trash.size} fotos esperando ser borradas (${formatSize(vm.trashBytes)}).",
                color = Muted, textAlign = TextAlign.Center,
            )
            Spacer(Modifier.height(20.dp))
            Button(onClick = onOpenTrash, colors = ButtonDefaults.buttonColors(containerColor = DeleteRed)) {
                Text("Revisar papelera")
            }
        } else {
            if (vm.freedBytes > 0) {
                Text("Has liberado ${formatSize(vm.freedBytes)} en total.", color = KeepGreen)
            }
            Spacer(Modifier.height(20.dp))
            TextButton(onClick = { vm.resetKept() }) {
                Text("Volver a revisar las que conservé", color = Accent)
            }
        }
    }
}

// ---------- Papelera ----------

@Composable
private fun TrashScreen(vm: PhotoViewModel, onBack: () -> Unit) {
    BackHandler(onBack = onBack)
    val ctx = LocalContext.current
    val deleteLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.StartIntentSenderForResult()
    ) { result ->
        if (result.resultCode == Activity.RESULT_OK) {
            vm.onDeleted()
            onBack()
        }
    }

    Column(Modifier.fillMaxSize().systemBarsPadding().padding(16.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onBack) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, "Volver", tint = Color.White)
            }
            Column {
                Text("Papelera", color = Color.White, fontSize = 24.sp, fontWeight = FontWeight.Bold)
                Text("${vm.trash.size} fotos · ${formatSize(vm.trashBytes)}", color = Muted, fontSize = 14.sp)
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
                    AsyncImage(
                        model = ImageRequest.Builder(ctx).data(photo.uri).crossfade(true).build(),
                        contentDescription = photo.name,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier
                            .aspectRatio(1f)
                            .clip(RoundedCornerShape(8.dp))
                            .background(CardBg)
                            .clickable { vm.restore(photo) },
                    )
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
            Text("Borrar ${vm.trash.size} fotos", fontSize = 16.sp, fontWeight = FontWeight.Bold)
        }
    }
}

// ---------- Utilidades ----------

private fun formatSize(bytes: Long): String = when {
    bytes >= 1L shl 30 -> String.format(Locale.US, "%.1f GB", bytes / 1073741824.0)
    bytes >= 1L shl 20 -> String.format(Locale.US, "%.1f MB", bytes / 1048576.0)
    else -> "${bytes / 1024} KB"
}

private val dateFormat = SimpleDateFormat("d 'de' MMMM 'de' yyyy", Locale.forLanguageTag("es"))

private fun formatDate(ms: Long): String = dateFormat.format(Date(ms))
