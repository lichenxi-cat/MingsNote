package com.catli.mingsnote.ui.screen

import androidx.compose.animation.*
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.res.painterResource
import androidx.compose.foundation.Image
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import com.catli.mingsnote.data.model.Note
import com.catli.mingsnote.ui.theme.AppDimensions
import com.catli.mingsnote.ui.theme.AppIcons
import com.catli.mingsnote.ui.viewmodel.NoteListViewModel
import com.catli.mingsnote.ui.component.AppScaffold
import com.catli.mingsnote.ui.component.AppTopBar
import com.catli.mingsnote.R
import kotlinx.datetime.toJavaInstant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun NoteListScreen(
    onNavigateToDetail: (Long) -> Unit,
    onNavigateToSettings: () -> Unit,
    viewModel: NoteListViewModel = hiltViewModel()
) {
    val notes by viewModel.notes.collectAsState()
    val searchQuery by viewModel.searchQuery.collectAsState()

    AppScaffold(
        topBar = {
            AppTopBar(
                title = {
                    val iconSize = run {
                        val textStyle = MaterialTheme.typography.headlineMedium
                        val density = LocalDensity.current
                        with(density) { (textStyle.fontSize.toPx() * 1.0f).toDp() }
                    }
                    Box(
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier
                                .align(Alignment.Center)
                                .offset(x = 24.dp) // 向右偏移补偿右侧按钮宽度
                        ) {
                            Image(
                                painter = painterResource(id = R.drawable.mingsnote_logo_rmbg),
                                contentDescription = null,
                                modifier = Modifier.size(iconSize)
                            )
                            Text(
                                text = stringResource(R.string.note_list_title),
                                style = MaterialTheme.typography.headlineMedium,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                },
                actions = {
                    IconButton(onClick = onNavigateToSettings) {
                        Icon(
                            imageVector = AppIcons.Settings,
                            contentDescription = stringResource(R.string.note_list_settings),
                            tint = MaterialTheme.colorScheme.primary
                        )
                    }
                },
                centered = true
            )
        },
        floatingActionButton = {
            ExtendedFloatingActionButton(
                onClick = { onNavigateToDetail(-1) },
                containerColor = MaterialTheme.colorScheme.primary,
                contentColor = MaterialTheme.colorScheme.onPrimary,
                modifier = Modifier.padding(AppDimensions.current.screenPadding)
            ) {
                Icon(
                    imageVector = AppIcons.Add,
                    contentDescription = stringResource(R.string.note_list_add_note)
                )
                Spacer(modifier = Modifier.width(AppDimensions.current.spaceSmall))
                Text(stringResource(R.string.note_list_new_note))
            }
        }
    ) { paddingValues ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(paddingValues)
                .background(MaterialTheme.colorScheme.background)
        ) {
            // 搜索栏
            SearchBar(
                query = searchQuery,
                onQueryChange = viewModel::updateSearchQuery,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(
                        horizontal = AppDimensions.current.screenPadding,
                        vertical = AppDimensions.current.spaceSmall
                    )
            )

            // 笔记列表
            AnimatedContent(
                targetState = notes.isEmpty(),
                label = "notes_content"
            ) { isEmpty ->
                if (isEmpty) {
                    EmptyState()
                } else {
                    LazyColumn(
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(
                            horizontal = AppDimensions.current.screenPadding,
                            vertical = AppDimensions.current.spaceMedium
                        ),
                        verticalArrangement = Arrangement.spacedBy(AppDimensions.current.cardSpacing)
                    ) {
                        items(
                            items = notes,
                            key = { it.id }
                        ) { note ->
                            NoteCard(
                                note = note,
                                onClick = { onNavigateToDetail(note.id) },
                                onDelete = { viewModel.deleteNote(note) }
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SearchBar(
    query: String,
    onQueryChange: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    OutlinedTextField(
        value = query,
        onValueChange = onQueryChange,
        modifier = modifier,
        placeholder = {
            Text(stringResource(R.string.note_list_search_placeholder))
        },
        leadingIcon = {
            Icon(
                imageVector = AppIcons.Search,
                contentDescription = stringResource(R.string.note_list_search),
                tint = MaterialTheme.colorScheme.onSurfaceVariant
            )
        },
        trailingIcon = {
            AnimatedVisibility(
                visible = query.isNotEmpty(),
                enter = fadeIn() + scaleIn(),
                exit = fadeOut() + scaleOut()
            ) {
                IconButton(onClick = { onQueryChange("") }) {
                    Icon(
                        imageVector = AppIcons.Clear,
                        contentDescription = stringResource(R.string.note_list_clear)
                    )
                }
            }
        },
        shape = RoundedCornerShape(16.dp),
        colors = OutlinedTextFieldDefaults.colors(
            focusedBorderColor = MaterialTheme.colorScheme.primary,
            unfocusedBorderColor = MaterialTheme.colorScheme.outline.copy(alpha = 0.5f)
        ),
        singleLine = true
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun NoteCard(
    note: Note,
    onClick: () -> Unit,
    onDelete: () -> Unit
) {
    var showDeleteDialog by remember { mutableStateOf(false) }

    Card(
        modifier = Modifier
            .fillMaxWidth()
            .animateContentSize(),
        onClick = onClick,
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceContainer.copy(alpha = 0.8f)
        ),
        elevation = CardDefaults.cardElevation(
            defaultElevation = AppDimensions.current.cardElevation,
            pressedElevation = AppDimensions.current.cardElevation * 2
        )
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(
                    horizontal = AppDimensions.current.cardPadding + AppDimensions.current.spaceSmall,
                    vertical = AppDimensions.current.cardPadding
                )
        ) {
            // 主要内容区域
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = AppDimensions.current.spaceSmall),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                // 标题或内容摘要
                Text(
                    text = note.title?.takeIf { it.isNotBlank() } ?: extractTextContent(note.content),
                    style = MaterialTheme.typography.bodyLarge,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier
                        .weight(1f)
                        .padding(
                            end = AppDimensions.current.spaceMedium,
                            top = AppDimensions.current.spaceExtraSmall,
                            bottom = AppDimensions.current.spaceExtraSmall
                        )
                )

                // 删除按钮
                IconButton(
                    onClick = { showDeleteDialog = true },
                    modifier = Modifier
                        .size(AppDimensions.current.iconSizeLarge)
                        .padding(AppDimensions.current.spaceExtraSmall)
                ) {
                    Icon(
                        imageVector = AppIcons.Delete,
                        contentDescription = stringResource(R.string.note_list_delete),
                        tint = MaterialTheme.colorScheme.error.copy(alpha = 0.7f),
                        modifier = Modifier.size(AppDimensions.current.iconSizeMedium)
                    )
                }
            }


            // 底部信息区域
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = AppDimensions.current.spaceExtraSmall),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                // 时间标签
                Surface(
                    shape = RoundedCornerShape(AppDimensions.current.spaceMedium),
                    color = MaterialTheme.colorScheme.primary.copy(alpha = 0.12f),
                    modifier = Modifier
                        .padding(vertical = AppDimensions.current.spaceExtraSmall)
                ) {
                    Text(
                        text = formatDateTime(note.updatedAt),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.padding(
                            horizontal = AppDimensions.current.spaceMedium,
                            vertical = AppDimensions.current.spaceSmall
                        )
                    )
                }

                // 右侧图标组
                Row(
                    horizontalArrangement = Arrangement.spacedBy(AppDimensions.current.spaceSmall),
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.padding(vertical = AppDimensions.current.spaceExtraSmall)
                ) {
                    // 提醒标记
                    if (note.hasReminder) {
                        Surface(
                            shape = CircleShape,
                            color = MaterialTheme.colorScheme.secondary.copy(alpha = 0.15f)
                        ) {
                            Icon(
                                imageVector = AppIcons.Notifications,
                                contentDescription = stringResource(R.string.note_list_has_reminder),
                                tint = MaterialTheme.colorScheme.secondary,
                                modifier = Modifier
                                    .padding(AppDimensions.current.spaceSmall)
                                    .size(AppDimensions.current.iconSizeSmall)
                            )
                        }
                    }

                    // 截图标记
                    if (note.extractedText != null) {
                        Surface(
                            shape = CircleShape,
                            color = MaterialTheme.colorScheme.tertiary.copy(alpha = 0.15f)
                        ) {
                            Icon(
                                imageVector = AppIcons.PhotoCamera,
                                contentDescription = stringResource(R.string.note_list_from_screenshot),
                                tint = MaterialTheme.colorScheme.tertiary,
                                modifier = Modifier
                                    .padding(AppDimensions.current.spaceSmall)
                                    .size(AppDimensions.current.iconSizeSmall)
                            )
                        }
                    }
                }
            }
        }
    }

    if (showDeleteDialog) {
        AlertDialog(
            onDismissRequest = { showDeleteDialog = false },
            title = { Text(stringResource(R.string.note_list_delete_note_title)) },
            text = { Text(stringResource(R.string.note_list_delete_note_message)) },
            confirmButton = {
                TextButton(
                    onClick = {
                        onDelete()
                        showDeleteDialog = false
                    }
                ) {
                    Text(stringResource(R.string.note_list_delete), color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = {
                TextButton(onClick = { showDeleteDialog = false }) {
                    Text(stringResource(R.string.note_detail_cancel))
                }
            }
        )
    }
}

@Composable
private fun EmptyState() {
    Box(
        modifier = Modifier.fillMaxSize(),
        contentAlignment = Alignment.Center
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(AppDimensions.current.spaceMedium)
        ) {
            Icon(
                imageVector = AppIcons.StickyNote,
                contentDescription = null,
                modifier = Modifier.size(AppDimensions.current.iconSizeLarge * 2.5f),
                tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.3f)
            )
            Text(
                text = stringResource(R.string.note_list_empty_title),
                style = MaterialTheme.typography.titleLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f)
            )
        }
    }
}

private fun formatDateTime(instant: kotlinx.datetime.Instant): String {
    val localDateTime = instant.toJavaInstant()
        .atZone(ZoneId.systemDefault())
        .toLocalDateTime()

    val formatter = DateTimeFormatter.ofLocalizedDateTime(FormatStyle.SHORT)
    return localDateTime.format(formatter)
}