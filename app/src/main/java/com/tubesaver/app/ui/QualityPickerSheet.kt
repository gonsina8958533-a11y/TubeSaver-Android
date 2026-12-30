package com.tubesaver.app.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AudioFile
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Videocam
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.tubesaver.app.FormatKind
import com.tubesaver.app.QualityOption
import com.tubesaver.app.QualityTier
import com.tubesaver.app.VideoMetadata
import com.tubesaver.app.YouTubeHelper

@Composable
fun QualityPickerSheetContent(
    metadata: VideoMetadata,
    onDismiss: () -> Unit,
    onDownload: (QualityOption) -> Unit,
    modifier: Modifier = Modifier
) {
    var activeKind by remember(metadata.url) { mutableStateOf(FormatKind.VIDEO) }
    val filteredOptions = remember(metadata.url, activeKind) {
        metadata.options.filter { it.kind == activeKind }
    }
    var selectedId by remember(metadata.url, activeKind) {
        mutableStateOf(
            filteredOptions.firstOrNull { it.recommended }?.id
                ?: filteredOptions.firstOrNull()?.id
        )
    }
    val selectedOption = filteredOptions.firstOrNull { it.id == selectedId }
        ?: filteredOptions.firstOrNull()

    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
        color = TubeColors.Surface,
        border = BorderStroke(1.dp, TubeColors.BorderStrong)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 18.dp, vertical = 14.dp)
        ) {
            // Drag handle
            Box(
                modifier = Modifier
                    .align(Alignment.CenterHorizontally)
                    .width(44.dp)
                    .height(5.dp)
                    .clip(CircleShape)
                    .background(Color.White.copy(alpha = 0.24f))
            )

            Spacer(Modifier.height(14.dp))

            // Header
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Choose format & quality",
                        color = TubeColors.TextPrimary,
                        fontSize = 19.sp,
                        fontWeight = FontWeight.ExtraBold
                    )
                    Text(
                        text = "Video (MP4) or Audio (MP3 / M4A) · Auto-saves to Downloads",
                        color = TubeColors.TextMuted,
                        fontSize = 12.sp
                    )
                }
                IconButton(onClick = onDismiss) {
                    Icon(
                        imageVector = Icons.Rounded.Close,
                        contentDescription = "Close",
                        tint = TubeColors.TextMuted
                    )
                }
            }

            Spacer(Modifier.height(10.dp))

            // Video preview strip
            Surface(
                shape = RoundedCornerShape(14.dp),
                color = Color.White.copy(alpha = 0.04f),
                border = BorderStroke(1.dp, TubeColors.Border),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier.padding(10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    AsyncImage(
                        model = metadata.thumbnailUrl,
                        contentDescription = metadata.title,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier
                            .width(92.dp)
                            .aspectRatio(16f / 9f)
                            .clip(RoundedCornerShape(9.dp))
                            .background(TubeColors.Background)
                    )
                    Spacer(Modifier.width(12.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = metadata.title,
                            color = TubeColors.TextPrimary,
                            fontSize = 13.5.sp,
                            fontWeight = FontWeight.Bold,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                        Spacer(Modifier.height(2.dp))
                        val meta = buildList {
                            add(metadata.channel)
                            val dur = YouTubeHelper.formatDuration(metadata.durationSec)
                            if (dur.isNotEmpty()) add(dur)
                        }.joinToString(" · ")
                        Text(
                            text = meta,
                            color = TubeColors.TextMuted,
                            fontSize = 11.5.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }

            Spacer(Modifier.height(12.dp))

            // Format tabs (Video MP4 / Audio MP3-M4A)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .background(Color.White.copy(alpha = 0.05f))
                    .padding(4.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                FormatTabButton(
                    label = "Video (MP4)",
                    icon = Icons.Rounded.Videocam,
                    selected = activeKind == FormatKind.VIDEO,
                    onClick = { activeKind = FormatKind.VIDEO },
                    modifier = Modifier.weight(1f)
                )
                FormatTabButton(
                    label = "Audio (MP3)",
                    icon = Icons.Rounded.AudioFile,
                    selected = activeKind == FormatKind.AUDIO,
                    onClick = { activeKind = FormatKind.AUDIO },
                    modifier = Modifier.weight(1f)
                )
            }

            Spacer(Modifier.height(12.dp))

            // Quality list
            LazyColumn(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 290.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
                contentPadding = PaddingValues(vertical = 2.dp)
            ) {
                items(filteredOptions, key = { it.id }) { opt ->
                    QualityOptionRow(
                        option = opt,
                        selected = opt.id == selectedOption?.id,
                        onClick = { selectedId = opt.id }
                    )
                }
            }

            Spacer(Modifier.height(14.dp))

            // Primary download button
            val gradient = Brush.horizontalGradient(listOf(TubeColors.Accent, TubeColors.AccentAlt))
            Button(
                onClick = { selectedOption?.let(onDownload) },
                enabled = selectedOption != null,
                colors = ButtonDefaults.buttonColors(containerColor = Color.Transparent),
                contentPadding = PaddingValues(0.dp),
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(52.dp)
                    .background(gradient, RoundedCornerShape(14.dp))
            ) {
                Icon(
                    imageVector = Icons.Rounded.Download,
                    contentDescription = null,
                    tint = Color.White,
                    modifier = Modifier.size(20.dp)
                )
                Spacer(Modifier.width(8.dp))
                val cta = if (selectedOption != null) {
                    val est = YouTubeHelper.formatBytes(selectedOption.estimatedBytes)
                    val estPart = if (est.isNotEmpty()) " (~$est)" else ""
                    "Download ${selectedOption.badge} ${selectedOption.ext}$estPart"
                } else {
                    "Download"
                }
                Text(
                    text = cta,
                    color = Color.White,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Bold
                )
            }
        }
    }
}

@Composable
private fun FormatTabButton(
    label: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier
            .height(42.dp)
            .clip(RoundedCornerShape(10.dp))
            .clickable(onClick = onClick),
        shape = RoundedCornerShape(10.dp),
        color = if (selected) TubeColors.Accent.copy(alpha = 0.22f) else Color.Transparent,
        border = if (selected) BorderStroke(1.dp, TubeColors.Accent.copy(alpha = 0.65f)) else null
    ) {
        Row(
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = if (selected) Color.White else TubeColors.TextMuted,
                modifier = Modifier.size(17.dp)
            )
            Spacer(Modifier.width(6.dp))
            Text(
                text = label,
                color = if (selected) Color.White else TubeColors.TextMuted,
                fontSize = 13.sp,
                fontWeight = FontWeight.Bold
            )
        }
    }
}

@Composable
private fun QualityOptionRow(
    option: QualityOption,
    selected: Boolean,
    onClick: () -> Unit
) {
    val tierColor = when (option.tier) {
        QualityTier.HIGH -> TubeColors.Success
        QualityTier.STANDARD -> TubeColors.Info
        QualityTier.BASIC -> TubeColors.Warning
    }
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .clickable(onClick = onClick),
        shape = RoundedCornerShape(14.dp),
        color = if (selected) TubeColors.Accent.copy(alpha = 0.14f) else Color.White.copy(alpha = 0.035f),
        border = BorderStroke(
            width = 1.dp,
            color = if (selected) TubeColors.Accent.copy(alpha = 0.8f) else TubeColors.Border
        )
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            // Radio dot
            Box(
                modifier = Modifier
                    .size(18.dp)
                    .clip(CircleShape)
                    .background(Color.Transparent)
                    .padding(1.dp),
                contentAlignment = Alignment.Center
            ) {
                Surface(
                    shape = CircleShape,
                    color = Color.Transparent,
                    border = BorderStroke(2.dp, if (selected) TubeColors.Accent else TubeColors.TextDim),
                    modifier = Modifier.size(18.dp)
                ) {
                    if (selected) {
                        Box(contentAlignment = Alignment.Center) {
                            Box(
                                modifier = Modifier
                                    .size(8.dp)
                                    .clip(CircleShape)
                                    .background(TubeColors.Accent)
                            )
                        }
                    }
                }
            }

            Spacer(Modifier.width(12.dp))

            Column(modifier = Modifier.weight(1f)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(
                        text = option.title,
                        color = TubeColors.TextPrimary,
                        fontSize = 13.5.sp,
                        fontWeight = FontWeight.Bold
                    )
                    Surface(
                        shape = RoundedCornerShape(999.dp),
                        color = tierColor.copy(alpha = 0.18f)
                    ) {
                        Text(
                            text = option.tier.label,
                            color = tierColor,
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp)
                        )
                    }
                }
                Text(
                    text = option.description,
                    color = TubeColors.TextMuted,
                    fontSize = 11.5.sp
                )
            }

            Column(horizontalAlignment = Alignment.End) {
                Text(
                    text = "${option.badge} ${option.ext}",
                    color = TubeColors.TextPrimary,
                    fontSize = 12.5.sp,
                    fontWeight = FontWeight.Bold
                )
                val est = YouTubeHelper.formatBytes(option.estimatedBytes)
                Text(
                    text = if (est.isNotEmpty()) "~$est" else "Auto",
                    color = TubeColors.TextMuted,
                    fontSize = 11.sp
                )
            }
        }
    }
}
