package com.tubesaver.app

import android.Manifest
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentPaste
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import coil.compose.AsyncImage
import com.tubesaver.app.ui.QualityPickerSheetContent
import com.tubesaver.app.ui.TubeColors
import com.tubesaver.app.ui.TubeSaverTheme
import com.yausername.youtubedl_android.YoutubeDL
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class MainActivity : ComponentActivity() {

    private val permissionsLauncher = registerForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        requestHelpfulPermissions()

        setContent {
            TubeSaverTheme {
                TubeSaverMainScreen()
            }
        }
    }

    private fun requestHelpfulPermissions() {
        val needed = mutableListOf<String>()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS)
            != PackageManager.PERMISSION_GRANTED
        ) {
            needed.add(Manifest.permission.POST_NOTIFICATIONS)
        }
        if (Build.VERSION.SDK_INT <= Build.VERSION_CODES.P &&
            ContextCompat.checkSelfPermission(this, Manifest.permission.WRITE_EXTERNAL_STORAGE)
            != PackageManager.PERMISSION_GRANTED
        ) {
            needed.add(Manifest.permission.WRITE_EXTERNAL_STORAGE)
        }
        if (needed.isNotEmpty()) {
            permissionsLauncher.launch(needed.toTypedArray())
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun TubeSaverMainScreen() {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    val engineReady by TubeSaverApp.engineReady.collectAsState()
    val engineError by TubeSaverApp.engineError.collectAsState()
    val jobs by DownloadStore.jobs.collectAsState()

    var urlInput by remember { mutableStateOf("") }
    var isFetching by remember { mutableStateOf(false) }
    var isUpdatingEngine by remember { mutableStateOf(false) }
    var errorMsg by remember { mutableStateOf<String?>(null) }
    var fetchedVideo by remember { mutableStateOf<VideoMetadata?>(null) }
    var showPickerSheet by remember { mutableStateOf(false) }

    fun fetchUrl(raw: String) {
        val valid = YouTubeHelper.extractYouTubeUrl(raw)
        if (valid == null) {
            errorMsg = "Please enter a valid YouTube link (youtube.com or youtu.be)."
            return
        }
        urlInput = valid
        errorMsg = null
        // Show picker INSTANTLY with clickable MP4/MP3 options — no waiting for Python!
        fetchedVideo = YouTubeHelper.instantMetadata(valid)
        showPickerSheet = true
        isFetching = true
        scope.launch {
            try {
                val quick = withContext(Dispatchers.IO) { YouTubeHelper.fetchQuickPreview(valid) }
                fetchedVideo = quick
            } finally {
                isFetching = false
            }
        }
    }

    LaunchedEffect(engineError) {
        if (engineError != null) errorMsg = engineError
    }

    Scaffold(
        containerColor = TubeColors.Background,
        modifier = Modifier.fillMaxSize()
    ) { innerPadding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .padding(innerPadding),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            // Top Header
            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(
                            modifier = Modifier
                                .size(40.dp)
                                .clip(RoundedCornerShape(12.dp))
                                .background(
                                    Brush.linearGradient(
                                        listOf(TubeColors.Accent, TubeColors.AccentAlt)
                                    )
                                ),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Download,
                                contentDescription = null,
                                tint = Color.White,
                                modifier = Modifier.size(22.dp)
                            )
                        }
                        Spacer(Modifier.width(10.dp))
                        Column {
                            Text(
                                text = "TubeSaver",
                                color = TubeColors.TextPrimary,
                                fontSize = 18.sp,
                                fontWeight = FontWeight.ExtraBold
                            )
                            Text(
                                text = if (engineReady) "Engine ready · Auto-save ON"
                                else "Initializing yt-dlp…",
                                color = if (engineReady) TubeColors.Success else TubeColors.Warning,
                                fontSize = 11.5.sp
                            )
                        }
                    }

                    OutlinedButton(
                        onClick = {
                            if (isUpdatingEngine || !engineReady) return@OutlinedButton
                            isUpdatingEngine = true
                            scope.launch {
                                try {
                                    val status = withContext(Dispatchers.IO) {
                                        YoutubeDL.getInstance().updateYoutubeDL(context)
                                    }
                                    Toast.makeText(
                                        context,
                                        "yt-dlp update: ${status?.name ?: "Done"}",
                                        Toast.LENGTH_SHORT
                                    ).show()
                                } catch (t: Throwable) {
                                    Toast.makeText(
                                        context,
                                        "Update failed: ${t.message}",
                                        Toast.LENGTH_SHORT
                                    ).show()
                                } finally {
                                    isUpdatingEngine = false
                                }
                            }
                        },
                        border = BorderStroke(1.dp, TubeColors.BorderStrong),
                        shape = RoundedCornerShape(11.dp),
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)
                    ) {
                        if (isUpdatingEngine) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(14.dp),
                                strokeWidth = 2.dp,
                                color = TubeColors.TextPrimary
                            )
                        } else {
                            Icon(
                                imageVector = Icons.Rounded.Refresh,
                                contentDescription = null,
                                tint = TubeColors.TextPrimary,
                                modifier = Modifier.size(15.dp)
                            )
                        }
                        Spacer(Modifier.width(5.dp))
                        Text(
                            text = "Update",
                            color = TubeColors.TextPrimary,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }
            }

            // Hero tip
            item {
                Surface(
                    shape = RoundedCornerShape(18.dp),
                    color = TubeColors.Surface,
                    border = BorderStroke(1.dp, TubeColors.Border),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(16.dp)) {
                        Text(
                            text = "Share directly from YouTube",
                            color = TubeColors.TextPrimary,
                            fontSize = 16.sp,
                            fontWeight = FontWeight.Bold
                        )
                        Spacer(Modifier.height(4.dp))
                        Text(
                            text = "Tap Share in YouTube → choose TubeSaver → pick MP4 or MP3 instantly. Videos save to Gallery (Movies/TubeSaver) & songs to Music/TubeSaver.",
                            color = TubeColors.TextMuted,
                            fontSize = 12.5.sp,
                            lineHeight = 18.sp
                        )
                        Spacer(Modifier.height(12.dp))

                        OutlinedTextField(
                            value = urlInput,
                            onValueChange = { urlInput = it },
                            placeholder = {
                                Text(
                                    "https://www.youtube.com/watch?v=...",
                                    color = TubeColors.TextDim,
                                    fontSize = 13.sp
                                )
                            },
                            singleLine = true,
                            shape = RoundedCornerShape(13.dp),
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedBorderColor = TubeColors.Accent,
                                unfocusedBorderColor = TubeColors.BorderStrong,
                                focusedTextColor = TubeColors.TextPrimary,
                                unfocusedTextColor = TubeColors.TextPrimary,
                                cursorColor = TubeColors.Accent,
                                focusedContainerColor = TubeColors.Background,
                                unfocusedContainerColor = TubeColors.Background
                            ),
                            trailingIcon = {
                                if (urlInput.isNotEmpty()) {
                                    IconButton(onClick = { urlInput = "" }) {
                                        Icon(
                                            Icons.Rounded.Close,
                                            contentDescription = "Clear",
                                            tint = TubeColors.TextDim
                                        )
                                    }
                                }
                            },
                            modifier = Modifier.fillMaxWidth()
                        )

                        Spacer(Modifier.height(10.dp))

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            OutlinedButton(
                                onClick = {
                                    val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                                    val clip = cm.primaryClip?.getItemAt(0)?.coerceToText(context)?.toString().orEmpty()
                                    if (clip.isBlank()) {
                                        Toast.makeText(context, "Clipboard is empty.", Toast.LENGTH_SHORT).show()
                                    } else {
                                        urlInput = clip.trim()
                                        if (YouTubeHelper.extractYouTubeUrl(clip) != null) {
                                            fetchUrl(clip)
                                        }
                                    }
                                },
                                border = BorderStroke(1.dp, TubeColors.BorderStrong),
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier.height(46.dp)
                            ) {
                                Icon(
                                    Icons.Rounded.ContentPaste,
                                    contentDescription = null,
                                    tint = TubeColors.TextPrimary,
                                    modifier = Modifier.size(16.dp)
                                )
                                Spacer(Modifier.width(6.dp))
                                Text("Paste", color = TubeColors.TextPrimary, fontWeight = FontWeight.SemiBold)
                            }

                            Button(
                                onClick = { fetchUrl(urlInput) },
                                enabled = !isFetching,
                                shape = RoundedCornerShape(12.dp),
                                colors = ButtonDefaults.buttonColors(containerColor = Color.Transparent),
                                contentPadding = PaddingValues(0.dp),
                                modifier = Modifier
                                    .weight(1f)
                                    .height(46.dp)
                                    .background(
                                        Brush.horizontalGradient(
                                            listOf(TubeColors.Accent, TubeColors.AccentAlt)
                                        ),
                                        RoundedCornerShape(12.dp)
                                    )
                            ) {
                                if (isFetching) {
                                    CircularProgressIndicator(
                                        modifier = Modifier.size(18.dp),
                                        strokeWidth = 2.dp,
                                        color = Color.White
                                    )
                                    Spacer(Modifier.width(8.dp))
                                    Text("Fetching…", color = Color.White, fontWeight = FontWeight.Bold)
                                } else {
                                    Text("Fetch Video", color = Color.White, fontWeight = FontWeight.Bold)
                                }
                            }
                        }

                        if (!errorMsg.isNullOrBlank()) {
                            Spacer(Modifier.height(10.dp))
                            Surface(
                                shape = RoundedCornerShape(10.dp),
                                color = TubeColors.Danger.copy(alpha = 0.14f),
                                border = BorderStroke(1.dp, TubeColors.Danger.copy(alpha = 0.35f)),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text(
                                    text = errorMsg!!,
                                    color = Color(0xFFFECACA),
                                    fontSize = 12.sp,
                                    modifier = Modifier.padding(10.dp)
                                )
                            }
                        }
                    }
                }
            }

            // Re-open picker for last fetched video
            fetchedVideo?.let { video ->
                item {
                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = TubeColors.Surface,
                        border = BorderStroke(1.dp, TubeColors.Border),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier.padding(12.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            AsyncImage(
                                model = video.thumbnailUrl,
                                contentDescription = video.title,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier
                                    .width(86.dp)
                                    .aspectRatio(16f / 9f)
                                    .clip(RoundedCornerShape(9.dp))
                                    .background(TubeColors.Background)
                            )
                            Spacer(Modifier.width(10.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = video.title,
                                    color = TubeColors.TextPrimary,
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.Bold,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = video.channel,
                                    color = TubeColors.TextMuted,
                                    fontSize = 11.5.sp,
                                    maxLines = 1
                                )
                            }
                            Spacer(Modifier.width(8.dp))
                            Button(
                                onClick = { showPickerSheet = true },
                                shape = RoundedCornerShape(10.dp),
                                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)
                            ) {
                                Text("Quality", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                            }
                        }
                    }
                }
            }

            // Downloads heading
            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            text = "Downloads",
                            color = TubeColors.TextPrimary,
                            fontSize = 16.sp,
                            fontWeight = FontWeight.Bold
                        )
                        Spacer(Modifier.width(8.dp))
                        Surface(
                            shape = CircleShape,
                            color = Color.White.copy(alpha = 0.08f)
                        ) {
                            Text(
                                text = jobs.size.toString(),
                                color = TubeColors.TextMuted,
                                fontSize = 11.5.sp,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                            )
                        }
                    }
                    Text(
                        text = "Gallery & Music",
                        color = TubeColors.TextDim,
                        fontSize = 11.5.sp
                    )
                }
            }

            if (jobs.isEmpty()) {
                item {
                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = Color.White.copy(alpha = 0.02f),
                        border = BorderStroke(1.dp, TubeColors.Border),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(28.dp),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            Text(
                                text = "No downloads yet",
                                color = TubeColors.TextMuted,
                                fontWeight = FontWeight.SemiBold
                            )
                            Spacer(Modifier.height(4.dp))
                            Text(
                                text = "Share any public YouTube video to TubeSaver or paste a link above.",
                                color = TubeColors.TextDim,
                                fontSize = 12.sp,
                                textAlign = TextAlign.Center
                            )
                        }
                    }
                }
            } else {
                items(jobs, key = { it.id }) { job ->
                    DownloadJobCard(
                        job = job,
                        onCancel = { DownloadService.cancel(context, job.id) },
                        onRemove = { DownloadStore.remove(job.id) }
                    )
                }
            }

            item {
                Text(
                    text = "Only download videos you own or have permission to save. DRM-protected, private, age-restricted, and members-only videos are not supported.",
                    color = TubeColors.TextDim,
                    fontSize = 11.sp,
                    textAlign = TextAlign.Center,
                    lineHeight = 16.sp,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 12.dp)
                )
            }
        }
    }

    // Bottom sheet quality picker inside MainActivity
    if (showPickerSheet && fetchedVideo != null) {
        val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        ModalBottomSheet(
            onDismissRequest = { showPickerSheet = false },
            sheetState = sheetState,
            containerColor = Color.Transparent,
            dragHandle = null
        ) {
            QualityPickerSheetContent(
                metadata = fetchedVideo!!,
                onDismiss = { showPickerSheet = false },
                onDownload = { opt ->
                    showPickerSheet = false
                    DownloadService.enqueue(context, fetchedVideo!!, opt.id)
                    Toast.makeText(
                        context,
                        "Downloading ${opt.badge} ${opt.ext}…",
                        Toast.LENGTH_SHORT
                    ).show()
                }
            )
        }
    }
}

@Composable
private fun DownloadJobCard(
    job: DownloadJob,
    onCancel: () -> Unit,
    onRemove: () -> Unit
) {
    val badgeColor = when (job.status) {
        DownloadStatus.COMPLETED -> TubeColors.Success
        DownloadStatus.PROCESSING -> TubeColors.Warning
        DownloadStatus.FAILED, DownloadStatus.CANCELLED -> TubeColors.Danger
        else -> TubeColors.Info
    }
    val isActive = job.status == DownloadStatus.QUEUED ||
        job.status == DownloadStatus.DOWNLOADING ||
        job.status == DownloadStatus.PROCESSING

    Surface(
        shape = RoundedCornerShape(15.dp),
        color = TubeColors.Surface,
        border = BorderStroke(1.dp, TubeColors.Border),
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier.padding(12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            AsyncImage(
                model = job.thumbnailUrl,
                contentDescription = job.title,
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .width(78.dp)
                    .aspectRatio(16f / 9f)
                    .clip(RoundedCornerShape(8.dp))
                    .background(TubeColors.Background)
            )
            Spacer(Modifier.width(10.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = job.title,
                    color = TubeColors.TextPrimary,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(Modifier.height(3.dp))
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Surface(
                        shape = RoundedCornerShape(999.dp),
                        color = badgeColor.copy(alpha = 0.16f)
                    ) {
                        Text(
                            text = job.status.name.lowercase().replaceFirstChar { it.uppercase() },
                            color = badgeColor,
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp)
                        )
                    }
                    Text(
                        text = "${job.qualityLabel} · ${job.statusLine}",
                        color = TubeColors.TextMuted,
                        fontSize = 11.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Spacer(Modifier.height(6.dp))
                LinearProgressIndicator(
                    progress = { (if (job.status == DownloadStatus.COMPLETED) 1f else job.progress / 100f).coerceIn(0f, 1f) },
                    color = if (job.status == DownloadStatus.COMPLETED) TubeColors.Success else TubeColors.Accent,
                    trackColor = Color.White.copy(alpha = 0.08f),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(5.dp)
                        .clip(CircleShape)
                )
                if (!job.error.isNullOrBlank() &&
                    (job.status == DownloadStatus.FAILED || job.status == DownloadStatus.CANCELLED)
                ) {
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = job.error,
                        color = Color(0xFFFCA5A5),
                        fontSize = 11.sp,
                        maxLines = 2
                    )
                }
            }
            Spacer(Modifier.width(6.dp))
            if (isActive) {
                OutlinedButton(
                    onClick = onCancel,
                    border = BorderStroke(1.dp, TubeColors.Danger.copy(alpha = 0.45f)),
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                    shape = RoundedCornerShape(9.dp)
                ) {
                    Text("Cancel", color = Color(0xFFFCA5A5), fontSize = 11.sp)
                }
            } else {
                val ctx = LocalContext.current
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (job.status == DownloadStatus.COMPLETED && !job.savedContentUri.isNullOrBlank()) {
                        OutlinedButton(
                            onClick = {
                                try {
                                    val viewIntent = Intent(Intent.ACTION_VIEW).apply {
                                        setDataAndType(
                                            Uri.parse(job.savedContentUri),
                                            job.savedMimeType ?: "*/*"
                                        )
                                        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                                    }
                                    ctx.startActivity(viewIntent)
                                } catch (_: Throwable) {
                                    Toast.makeText(
                                        ctx,
                                        "No app found to open this file.",
                                        Toast.LENGTH_SHORT
                                    ).show()
                                }
                            },
                            border = BorderStroke(1.dp, TubeColors.Success.copy(alpha = 0.55f)),
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                            shape = RoundedCornerShape(9.dp)
                        ) {
                            Text("Play", color = Color(0xFF86EFAC), fontSize = 11.sp, fontWeight = FontWeight.Bold)
                        }
                    }
                    IconButton(onClick = onRemove) {
                        Icon(
                            imageVector = Icons.Rounded.Close,
                            contentDescription = "Remove",
                            tint = TubeColors.TextDim
                        )
                    }
                }
            }
        }
    }
}
