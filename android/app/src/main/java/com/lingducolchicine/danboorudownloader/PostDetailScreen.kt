package com.lingducolchicine.danboorudownloader

import android.Manifest
import android.app.DownloadManager
import android.content.Context
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.webkit.MimeTypeMap
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.StringRes
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.rememberTransformableState
import androidx.compose.foundation.gestures.transformable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import coil3.compose.AsyncImage
import coil3.compose.SubcomposeAsyncImage
import java.util.Locale
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun PostDetailScreen(
    postId: Long,
    initialDetail: PostDetail?,
    account: DanbooruAccount?,
    customDownloadLocation: Boolean,
    onBack: () -> Unit,
    onTagClick: (SelectedTag) -> Unit,
    onBlockTag: (SelectedTag) -> Unit,
    onDownloadQueued: (PostDetail, Long) -> Unit,
    modifier: Modifier = Modifier,
) {
    var detail by remember(postId) { mutableStateOf(initialDetail) }
    var error by remember(postId) { mutableStateOf<String?>(null) }
    var retry by remember(postId) { mutableIntStateOf(0) }
    var tagToBlock by remember(postId) { mutableStateOf<SelectedTag?>(null) }
    var showOriginal by remember(postId) { mutableStateOf(false) }
    val context = LocalContext.current
    val resources = LocalResources.current

    LaunchedEffect(postId, retry) {
        if (detail != null && retry == 0) return@LaunchedEffect
        error = null
        try {
            detail = withContext(Dispatchers.IO) { fetchPostDetail(postId, account) }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            error = e.message ?: context.getString(R.string.network_error)
        }
    }

    val startDownload: (PostDetail) -> Unit = { post ->
        try {
            val downloadId = enqueueOriginalDownload(context, post, notifyCompletion = !customDownloadLocation)
            onDownloadQueued(post, downloadId)
            Toast.makeText(context, R.string.download_started, Toast.LENGTH_SHORT).show()
        } catch (e: Exception) {
            Toast.makeText(
                context,
                resources.getString(R.string.download_failed,
                    e.message?.let { localizedErrorMessage(context, it) }
                        ?: resources.getString(R.string.unknown_error)),
                Toast.LENGTH_LONG,
            ).show()
        }
    }
    val storagePermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) detail?.let(startDownload)
        else Toast.makeText(context, R.string.download_permission_denied, Toast.LENGTH_SHORT).show()
    }

    BackHandler(onBack = onBack)
    Scaffold(
        modifier = modifier,
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.post_detail_title, postId), fontWeight = FontWeight.Bold) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(
                            painterResource(R.drawable.ic_chevron_right),
                            contentDescription = stringResource(R.string.back_to_results),
                            modifier = Modifier.rotate(180f),
                        )
                    }
                },
            )
        },
    ) { innerPadding ->
        Box(Modifier.fillMaxSize().padding(innerPadding), contentAlignment = Alignment.TopCenter) {
            when {
                error != null -> Column(
                    modifier = Modifier.padding(24.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Text(stringResource(R.string.post_detail_error,
                        localizedErrorMessage(context, error!!)))
                    TextButton(onClick = { retry++ }) { Text(stringResource(R.string.retry)) }
                }
                detail == null -> CircularProgressIndicator(Modifier.align(Alignment.Center))
                else -> PostDetailContent(
                    post = detail!!,
                    onDownload = { post ->
                        if (
                            Build.VERSION.SDK_INT < Build.VERSION_CODES.Q &&
                            context.checkSelfPermission(Manifest.permission.WRITE_EXTERNAL_STORAGE) != PackageManager.PERMISSION_GRANTED
                        ) {
                            storagePermission.launch(Manifest.permission.WRITE_EXTERNAL_STORAGE)
                        } else startDownload(post)
                    },
                    onTagClick = onTagClick,
                    onTagLongClick = { tagToBlock = it },
                    onOpenImage = { showOriginal = true },
                )
            }
        }
    }
    tagToBlock?.let { tag ->
        AlertDialog(
            onDismissRequest = { tagToBlock = null },
            title = { Text(stringResource(R.string.block_tag_title)) },
            text = { Text(stringResource(R.string.block_tag_confirm, tag.label)) },
            confirmButton = { TextButton(onClick = {
                tagToBlock = null
                onBlockTag(tag)
            }) { Text(stringResource(R.string.block_tag_action)) } },
            dismissButton = { TextButton(onClick = { tagToBlock = null }) {
                Text(stringResource(R.string.cancel_selection))
            } },
        )
    }
    if (showOriginal) detail?.let { post ->
        OriginalImageDialog(post, onDismiss = { showOriginal = false })
    }
}

@Composable
private fun OriginalImageDialog(post: PostDetail, onDismiss: () -> Unit) {
    val imageUrl = post.fileUrl ?: post.largeFileUrl ?: post.previewUrl ?: return
    var scale by remember(imageUrl) { mutableFloatStateOf(1f) }
    var offset by remember(imageUrl) { mutableStateOf(Offset.Zero) }
    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        BoxWithConstraints(Modifier.fillMaxSize().background(Color.Black)) {
            val width = constraints.maxWidth.toFloat()
            val height = constraints.maxHeight.toFloat()
            val ratio = if (post.width > 0 && post.height > 0) post.width.toFloat() / post.height else 1f
            val fittedWidth = minOf(width, height * ratio)
            val fittedHeight = minOf(height, width / ratio)
            val transform = rememberTransformableState { centroid, zoomChange, panChange, _ ->
                val newScale = (scale * zoomChange).coerceIn(1f, 6f)
                val factor = newScale / scale
                val focus = if (centroid.x.isFinite() && centroid.y.isFinite()) {
                    centroid - Offset(width / 2f, height / 2f)
                } else Offset.Zero
                val maxX = ((fittedWidth * newScale - width) / 2f).coerceAtLeast(0f)
                val maxY = ((fittedHeight * newScale - height) / 2f).coerceAtLeast(0f)
                offset = Offset(
                    (offset.x * factor + focus.x * (1f - factor) + panChange.x).coerceIn(-maxX, maxX),
                    (offset.y * factor + focus.y * (1f - factor) + panChange.y).coerceIn(-maxY, maxY),
                )
                scale = newScale
            }
            Box(Modifier.fillMaxSize().transformable(transform)) {
                AsyncImage(
                    model = imageUrl,
                    contentDescription = stringResource(R.string.post_image_description, post.id),
                    contentScale = ContentScale.Fit,
                    modifier = Modifier.fillMaxSize().graphicsLayer {
                        scaleX = scale
                        scaleY = scale
                        translationX = offset.x
                        translationY = offset.y
                    },
                )
            }
            Surface(
                modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = 24.dp),
                shape = CircleShape,
                color = MaterialTheme.colorScheme.surfaceContainerHigh,
            ) {
                IconButton(onClick = onDismiss) {
                    Icon(painterResource(R.drawable.ic_x), contentDescription = stringResource(R.string.close_original_image))
                }
            }
        }
    }
}

@Composable
private fun PostDetailContent(
    post: PostDetail,
    onDownload: (PostDetail) -> Unit,
    onTagClick: (SelectedTag) -> Unit,
    onTagLongClick: (SelectedTag) -> Unit,
    onOpenImage: () -> Unit,
) {
    val uriHandler = LocalUriHandler.current
    Column(
        modifier = Modifier.widthIn(max = 600.dp).fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        val imageUrl = post.fileUrl ?: post.largeFileUrl ?: post.previewUrl
        if (imageUrl != null) {
            BoxWithConstraints(Modifier.fillMaxWidth()) {
                val ratio = if (post.width > 0 && post.height > 0) {
                    post.width.toFloat() / post.height
                } else 1f
                val imageHeight = (maxWidth / ratio).coerceIn(220.dp, 640.dp)
                Box(
                    modifier = Modifier.fillMaxWidth().height(imageHeight)
                        .clip(MaterialTheme.shapes.large)
                        .background(MaterialTheme.colorScheme.surfaceContainerHigh, MaterialTheme.shapes.large)
                        .clickable(onClickLabel = stringResource(R.string.view_original_image), onClick = onOpenImage),
                    contentAlignment = Alignment.Center,
                ) {
                    SubcomposeAsyncImage(
                        model = imageUrl,
                        contentDescription = stringResource(R.string.post_image_description, post.id),
                        contentScale = ContentScale.Fit,
                        modifier = Modifier.fillMaxSize(),
                        loading = {
                            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                                post.previewUrl?.takeIf { it != imageUrl }?.let { preview ->
                                    AsyncImage(
                                        model = preview,
                                        contentDescription = null,
                                        contentScale = ContentScale.Fit,
                                        modifier = Modifier.fillMaxSize(),
                                    )
                                }
                                CircularProgressIndicator(Modifier.size(32.dp))
                            }
                        },
                        error = {
                            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                                Text(stringResource(R.string.post_image_unavailable))
                            }
                        },
                    )
                }
            }
        } else {
            Text(stringResource(R.string.post_image_unavailable))
        }

        Button(
            onClick = { onDownload(post) },
            enabled = post.fileUrl != null,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Icon(painterResource(R.drawable.ic_image_down), contentDescription = null)
            Text(stringResource(R.string.download_original), modifier = Modifier.padding(start = 8.dp))
        }
        if (post.fileUrl == null) {
            Text(
                stringResource(R.string.original_unavailable),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                style = MaterialTheme.typography.bodySmall,
            )
        }

        HorizontalDivider()
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            DetailInfoRow(stringResource(R.string.post_id), post.id.toString())
            val source = post.source.ifBlank { "—" }
            val sourceIsLink = source.startsWith("https://") || source.startsWith("http://")
            Row(Modifier.fillMaxWidth()) {
                Text(
                    stringResource(R.string.post_source),
                    modifier = Modifier.width(96.dp),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    style = MaterialTheme.typography.labelMedium,
                )
                Text(
                    source,
                    modifier = Modifier.weight(1f).then(
                        if (sourceIsLink) Modifier.clickable { runCatching { uriHandler.openUri(source) } } else Modifier,
                    ),
                    color = if (sourceIsLink) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                    style = MaterialTheme.typography.bodyMedium,
                )
            }
            DetailInfoRow(
                stringResource(R.string.post_dimensions),
                if (post.width > 0 && post.height > 0) "${post.width} × ${post.height}" else "—",
            )
            DetailInfoRow(stringResource(R.string.post_format), post.fileExt.uppercase(Locale.ROOT).ifBlank { "—" })
            DetailInfoRow(stringResource(R.string.post_size), formatFileSize(post.fileSize))
        }

        HorizontalDivider()
        DetailTagSection(R.string.tag_category_artist, post.artistTags, 1, onTagClick, onTagLongClick)
        DetailTagSection(R.string.tag_category_character, post.characterTags, 4, onTagClick, onTagLongClick)
        DetailTagSection(R.string.tag_category_copyright, post.copyrightTags, 3, onTagClick, onTagLongClick)
        DetailTagSection(R.string.tag_category_general, post.generalTags, 0, onTagClick, onTagLongClick)
        DetailTagSection(R.string.tag_category_meta, post.metaTags, 5, onTagClick, onTagLongClick)
    }
}

@Composable
private fun DetailInfoRow(label: String, value: String) {
    Row(Modifier.fillMaxWidth()) {
        Text(
            label,
            modifier = Modifier.width(96.dp),
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            style = MaterialTheme.typography.labelMedium,
        )
        Text(value, modifier = Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
    }
}

@Composable
private fun DetailTagSection(
    @StringRes title: Int,
    tags: List<String>,
    category: Int,
    onTagClick: (SelectedTag) -> Unit,
    onTagLongClick: (SelectedTag) -> Unit,
) {
    if (tags.isEmpty()) return
    val dark = MaterialTheme.colorScheme.background.luminance() < 0.5f
    val (container, content) = tagChipColors(category, dark)
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(stringResource(title), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            tags.forEach { tag ->
                val description = stringResource(R.string.add_detail_tag_to_search, tag)
                val blockDescription = stringResource(R.string.block_tag_long_press, tag)
                val selectedTag = SelectedTag(tag, tag, category)
                Surface(
                    modifier = Modifier.combinedClickable(
                        onClickLabel = description,
                        onLongClickLabel = blockDescription,
                        onClick = { onTagClick(selectedTag) },
                        onLongClick = { onTagLongClick(selectedTag) },
                    ),
                    shape = RoundedCornerShape(8.dp),
                    color = container,
                    contentColor = content,
                ) {
                    Text(tag, modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                        style = MaterialTheme.typography.labelLarge,
                        maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
        }
    }
}

internal fun formatFileSize(bytes: Long): String = when {
    bytes <= 0L -> "—"
    bytes >= 1024 * 1024 -> String.format(Locale.US, "%.2f MB", bytes / 1024.0 / 1024.0)
    bytes >= 1024 -> String.format(Locale.US, "%.1f KB", bytes / 1024.0)
    else -> "$bytes B"
}

internal fun enqueueOriginalDownload(context: Context, post: PostDetail, notifyCompletion: Boolean = true): Long =
    enqueueOriginalDownload(context, post.id, requireNotNull(post.fileUrl), post.fileExt, notifyCompletion)

internal fun enqueueOriginalDownload(
    context: Context, id: Long, url: String, fileExt: String, notifyCompletion: Boolean = true,
): Long {
    val extension = fileExt.lowercase(Locale.ROOT).takeIf { it.matches(Regex("[a-z0-9]{1,8}")) }
        ?: Uri.parse(url).lastPathSegment?.substringAfterLast('.')
            ?.lowercase(Locale.ROOT)?.takeIf { it.matches(Regex("[a-z0-9]{1,8}")) }
        ?: "jpg"
    val filename = "DanbooruDownloader-$id-${System.currentTimeMillis()}.$extension"
    val request = DownloadManager.Request(Uri.parse(url))
        .setTitle(context.getString(R.string.post_detail_title, id))
        .setNotificationVisibility(if (notifyCompletion) DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED
            else DownloadManager.Request.VISIBILITY_VISIBLE)
        .setDestinationInExternalPublicDir(Environment.DIRECTORY_DOWNLOADS, filename)
        .setMimeType(MimeTypeMap.getSingleton().getMimeTypeFromExtension(extension) ?: "application/octet-stream")
    val manager = context.getSystemService(Context.DOWNLOAD_SERVICE) as DownloadManager
    return manager.enqueue(request)
}
