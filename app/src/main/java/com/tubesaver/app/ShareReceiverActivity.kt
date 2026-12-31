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
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.core.content.ContextCompat
import com.tubesaver.app.ui.QualityPickerSheetContent
import com.tubesaver.app.ui.TubeSaverTheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Translucent bottom-sheet overlay launched straight from YouTube's Share sheet.
 * Opens INSTANTLY (<100ms) with MP4 / MP3 quality buttons already clickable — no waiting
 * for Python/yt-dlp to boot! Title, channel & HD thumbnail fill in via fast oEmbed (~300ms).
 */
class ShareReceiverActivity : ComponentActivity() {

    private var pendingDownload: Pair<VideoMetadata, String>? = null

    private val notifPermLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) {
        pendingDownload?.let { (meta, qualityId) ->
            pendingDownload = null
            dispatchDownload(meta, qualityId)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val sharedText = intent?.getStringExtra(Intent.EXTRA_TEXT) ?: ""
        val subjectHint = intent?.getStringExtra(Intent.EXTRA_SUBJECT)
        val validUrl = YouTubeHelper.extractYouTubeUrl(sharedText)
            ?: YouTubeHelper.extractYouTubeUrl(subjectHint)

        if (validUrl == null) {
            Toast.makeText(
                this,
                "Please share a valid YouTube video link.",
                Toast.LENGTH_SHORT
            ).show()
            finish()
            return
        }

        // Kick off lightweight engine warm-up in background while user picks quality.
        (applicationContext as? TubeSaverApp)?.retryInit()

        setContent {
            TubeSaverTheme {
                ShareOverlayScreen(
                    url = validUrl,
                    hintTitle = subjectHint,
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
            "Downloading ${YouTubeHelper.formatLabel(qualityId)}…",
            Toast.LENGTH_SHORT
        ).show()
        finish()
    }
}

@Composable
private fun ShareOverlayScreen(
    url: String,
    hintTitle: String?,
    onDismiss: () -> Unit,
    onDownloadSelected: (VideoMetadata, QualityOption) -> Unit
) {
    // Open instantly with clickable MP4 / MP3 options in 0ms!
    var metadata by remember(url) {
        mutableStateOf(YouTubeHelper.instantMetadata(url, hintTitle))
    }

    // Fetch real title, channel & thumbnail fast (~200-400ms) via oEmbed in background.
    LaunchedEffect(url) {
        val quick = withContext(Dispatchers.IO) { YouTubeHelper.fetchQuickPreview(url) }
        metadata = quick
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
            QualityPickerSheetContent(
                metadata = metadata,
                onDismiss = onDismiss,
                onDownload = { opt -> onDownloadSelected(metadata, opt) }
            )
        }
    }
}
