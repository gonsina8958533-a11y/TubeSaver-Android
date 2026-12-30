package com.tubesaver.app

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import com.tubesaver.app.ui.QualityPickerSheetContent
import com.tubesaver.app.ui.TubeColors
import com.tubesaver.app.ui.TubeSaverTheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Translucent bottom-sheet overlay launched straight from YouTube's Share sheet.
 * Lets the user pick MP4 / MP3 and quality without leaving YouTube, then downloads
 * silently in the background via DownloadService and auto-saves to Downloads/TubeSaver.
 */
class ShareReceiverActivity : ComponentActivity() {

    private var pendingDownload: Pair<VideoMetadata, String>? = null

    private val notifPermLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) {
        // Proceed with the download regardless; notification shows if granted.
        pendingDownload?.let { (meta, qualityId) ->
            pendingDownload = null
            dispatchDownload(meta, qualityId)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val sharedText = intent?.getStringExtra(Intent.EXTRA_TEXT)
            ?: intent?.getStringExtra(Intent.EXTRA_SUBJECT)
            ?: ""
        val validUrl = YouTubeHelper.extractYouTubeUrl(sharedText)

        if (validUrl == null) {
            Toast.makeText(
                this,
                "Please share a valid YouTube video link.",
                Toast.LENGTH_SHORT
            ).show()
            finish()
            return
        }

        setContent {
            TubeSaverTheme {
                ShareOverlayScreen(
                    url = validUrl,
                    onDismiss = { finish() },
                    onDownloadSelected = { meta, opt ->
                        startDownloadWithPermission(meta, opt.id)
                    }
                )
            }
        }
    }

    private fun startDownloadWithPermission(meta: VideoMetadata, qualityId: String) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS)
            != PackageManager.PERMISSION_GRANTED
        ) {
            pendingDownload = meta to qualityId
            notifPermLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
            return
        }
        dispatchDownload(meta, qualityId)
    }

    private fun dispatchDownload(meta: VideoMetadata, qualityId: String) {
        DownloadService.enqueue(applicationContext, meta, qualityId)
        Toast.makeText(
            applicationContext,
            "Downloading ${YouTubeHelper.formatLabel(qualityId)} in background…",
            Toast.LENGTH_SHORT
        ).show()
        finish()
    }
}

@Composable
private fun ShareOverlayScreen(
    url: String,
    onDismiss: () -> Unit,
    onDownloadSelected: (VideoMetadata, QualityOption) -> Unit
) {
    val engineReady by TubeSaverApp.engineReady.collectAsState()
    var metadata by remember { mutableStateOf<VideoMetadata?>(null) }
    var errorMsg by remember { mutableStateOf<String?>(null) }
    var loading by remember { mutableStateOf(true) }

    LaunchedEffect(url, engineReady) {
        if (!engineReady) return@LaunchedEffect
        loading = true
        errorMsg = null
        try {
            val info = withContext(Dispatchers.IO) { YouTubeHelper.fetchVideoMetadata(url) }
            if (info.isLive) {
                errorMsg = "Active live streams cannot be downloaded while live."
            } else {
                metadata = info
            }
        } catch (t: Throwable) {
            errorMsg = YouTubeHelper.friendlyError(t)
        } finally {
            loading = false
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onDismiss
            ),
        contentAlignment = Alignment.BottomCenter
    ) {
        Box(
            modifier = Modifier.clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = {}
            )
        ) {
            when {
                metadata != null -> {
                    QualityPickerSheetContent(
                        metadata = metadata!!,
                        onDismiss = onDismiss,
                        onDownload = { opt -> onDownloadSelected(metadata!!, opt) }
                    )
                }

                errorMsg != null -> {
                    StatusBottomSheet(
                        title = "Cannot fetch video",
                        message = errorMsg!!,
                        isLoading = false,
                        onClose = onDismiss
                    )
                }

                else -> {
                    StatusBottomSheet(
                        title = if (engineReady) "Fetching video details…" else "Starting TubeSaver engine…",
                        message = "Loading available MP4 & MP3 qualities",
                        isLoading = true,
                        onClose = onDismiss
                    )
                }
            }
        }
    }
}

@Composable
private fun StatusBottomSheet(
    title: String,
    message: String,
    isLoading: Boolean,
    onClose: () -> Unit
) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
        color = TubeColors.Surface,
        border = BorderStroke(1.dp, TubeColors.BorderStrong)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            Box(
                modifier = Modifier
                    .width(44.dp)
                    .height(5.dp)
                    .clip(CircleShape)
                    .background(Color.White.copy(alpha = 0.24f))
            )
            Spacer(Modifier.height(20.dp))
            if (isLoading) {
                CircularProgressIndicator(color = TubeColors.Accent)
                Spacer(Modifier.height(16.dp))
            }
            Text(
                text = title,
                color = TubeColors.TextPrimary,
                fontSize = 17.sp,
                fontWeight = FontWeight.Bold,
                textAlign = TextAlign.Center
            )
            Spacer(Modifier.height(6.dp))
            Text(
                text = message,
                color = if (isLoading) TubeColors.TextMuted else Color(0xFFFCA5A5),
                fontSize = 13.sp,
                textAlign = TextAlign.Center
            )
            if (!isLoading) {
                Spacer(Modifier.height(16.dp))
                Button(onClick = onClose, shape = RoundedCornerShape(12.dp)) {
                    Text("Close")
                }
            }
        }
    }
}
