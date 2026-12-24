package com.nuvio.tv.ui.screens.collection

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Reorder
import androidx.tv.material3.Switch
import androidx.tv.material3.SwitchDefaults
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.toggleableState
import androidx.compose.ui.state.ToggleableState
import androidx.tv.material3.Card
import androidx.tv.material3.CardDefaults
import androidx.tv.material3.Icon
import androidx.activity.compose.BackHandler
import com.nuvio.tv.ui.theme.NuvioTheme

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.tv.material3.Border
import androidx.tv.material3.Button
import androidx.tv.material3.ButtonDefaults
import androidx.tv.material3.ClickableSurfaceDefaults
import androidx.tv.material3.ExperimentalTvMaterial3Api
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Surface
import androidx.tv.material3.Text
import com.nuvio.tv.domain.model.AddonCatalogCollectionSource
import com.nuvio.tv.domain.model.CollectionSource
import com.nuvio.tv.ui.components.NuvioDialog
import com.nuvio.tv.ui.components.tvReorderDisabledFocusBorder
import com.nuvio.tv.R
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextDirection

internal suspend fun requestFocusWhenReady(
    requester: FocusRequester,
    maxFrames: Int = 8
): Boolean {
    repeat(maxFrames) {
        val focused = runCatching { requester.requestFocus() }.getOrDefault(false)
        if (focused) return true
        withFrameNanos { }
    }
    return false
}

internal fun Modifier.trapHorizontalFocus(): Modifier = this
    .focusProperties {
        onExit = {
            if (requestedFocusDirection == FocusDirection.Left ||
                requestedFocusDirection == FocusDirection.Right
            ) {
                cancelFocusChange()
            }
        }
    }
    .focusGroup()

internal fun Modifier.blockHorizontalFocus(): Modifier = this
    .focusProperties {
        left = FocusRequester.Cancel
        right = FocusRequester.Cancel
    }

internal fun Modifier.focusEntryTarget(
    target: FocusRequester
): Modifier = this
    .focusProperties {
        onEnter = {
            if (requestedFocusDirection == FocusDirection.Up ||
                requestedFocusDirection == FocusDirection.Down
            ) {
                runCatching { target.requestFocus() }
            }
        }
        onExit = {
            if (requestedFocusDirection == FocusDirection.Left ||
                requestedFocusDirection == FocusDirection.Right
            ) {
                cancelFocusChange()
            }
        }
    }
    .focusGroup()

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
fun NuvioTextField(
    value: String,
    onValueChange: (String) -> Unit,
    modifier: Modifier = Modifier,
    placeholder: String = "",
    focusRequester: FocusRequester? = null
) {
    var isEditing by remember { mutableStateOf(false) }
    val textFieldFocusRequester = remember { FocusRequester() }
    val surfaceFocusRequester = focusRequester ?: remember { FocusRequester() }
    val keyboardController = LocalSoftwareKeyboardController.current

    LaunchedEffect(isEditing) {
        if (isEditing) {
            requestFocusWhenReady(textFieldFocusRequester)
        }
    }

    BackHandler(enabled = isEditing) {
        isEditing = false
        keyboardController?.hide()
        runCatching { surfaceFocusRequester.requestFocus() }
    }

    Surface(
        onClick = { isEditing = true },
        modifier = modifier.focusRequester(surfaceFocusRequester),
        colors = ClickableSurfaceDefaults.colors(
            containerColor = NuvioTheme.colors.BackgroundElevated,
            focusedContainerColor = NuvioTheme.colors.BackgroundElevated
        ),
        border = ClickableSurfaceDefaults.border(
            border = Border(
                border = BorderStroke(NuvioTheme.spacing.hairline, NuvioTheme.colors.Border),
                shape = RoundedCornerShape(NuvioTheme.radii.md)
            ),
            focusedBorder = Border(
                border = NuvioTheme.focusRing.border(NuvioTheme.spacing.xxs),
                shape = RoundedCornerShape(NuvioTheme.radii.md)
            )
        ),
        shape = ClickableSurfaceDefaults.shape(RoundedCornerShape(NuvioTheme.radii.md)),
        scale = ClickableSurfaceDefaults.scale(focusedScale = 1f)
    ) {
        Box(modifier = Modifier.padding(NuvioTheme.spacing.md)) {
            BasicTextField(
                value = value,
                onValueChange = onValueChange,
                modifier = Modifier
                    .fillMaxWidth()
                    .focusProperties { canFocus = isEditing }
                    .focusRequester(textFieldFocusRequester)
                    .onFocusChanged {
                        if (!it.isFocused && isEditing) {
                            isEditing = false
                            keyboardController?.hide()
                        }
                    },
                singleLine = true,
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                keyboardActions = KeyboardActions(
                    onDone = {
                        isEditing = false
                        keyboardController?.hide()
                        runCatching { surfaceFocusRequester.requestFocus() }
                    }
                ),
                textStyle = MaterialTheme.typography.bodyMedium.copy(
                    color = NuvioTheme.colors.TextPrimary,
                                            textDirection = TextDirection.Content
                ),
                cursorBrush = SolidColor(if (isEditing) NuvioTheme.colors.Primary else Color.Transparent),
                decorationBox = { innerTextField ->
                    if (value.isEmpty() && placeholder.isNotEmpty()) {
                        Text(
                            text = placeholder,
                            style = MaterialTheme.typography.bodyMedium,
                            color = NuvioTheme.colors.TextTertiary
                        )
                    }
                    innerTextField()
                }
            )
        }
    }
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
fun NuvioButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    content: @Composable () -> Unit
) {
    Button(
        onClick = onClick,
        modifier = modifier.then(if (!enabled) Modifier.alpha(0.35f) else Modifier),
        enabled = enabled,
        colors = ButtonDefaults.colors(
            containerColor = NuvioTheme.colors.BackgroundCard,
            contentColor = NuvioTheme.colors.TextPrimary,
            focusedContainerColor = NuvioTheme.colors.FocusBackground,
            focusedContentColor = NuvioTheme.colors.Primary
        ),
        border = ButtonDefaults.border(
            focusedBorder = Border(
                border = NuvioTheme.focusRing.border(NuvioTheme.spacing.xxs),
                shape = RoundedCornerShape(NuvioTheme.radii.md)
            ),
            focusedDisabledBorder = tvReorderDisabledFocusBorder(RoundedCornerShape(NuvioTheme.radii.md))
        ),
        shape = ButtonDefaults.shape(RoundedCornerShape(NuvioTheme.radii.md)),
        content = { content() }
    )
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
internal fun UnsavedChangesDialog(
    title: String,
    subtitle: String,
    canSave: Boolean,
    isSaving: Boolean = false,
    onSave: () -> Unit,
    onDiscard: () -> Unit,
    onDismiss: () -> Unit
) {
    val primaryFocusRequester = remember { FocusRequester() }

    LaunchedEffect(Unit) {
        requestFocusWhenReady(primaryFocusRequester, maxFrames = 10)
    }

    NuvioDialog(
        onDismiss = { if (!isSaving) onDismiss() },
        title = title,
        subtitle = subtitle,
        width = 560.dp,
        suppressFirstKeyUp = false
    ) {
        BackHandler(enabled = !isSaving) { onDismiss() }
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(NuvioTheme.spacing.md, Alignment.End)
        ) {
            Button(
                onClick = onDiscard,
                enabled = !isSaving,
                modifier = (if (canSave) Modifier else Modifier.focusRequester(primaryFocusRequester))
                    .semantics { role = Role.Button }
            ) {
                Text(stringResource(R.string.collections_cancel))
            }
            if (canSave) {
                Button(
                    onClick = onSave,
                    enabled = !isSaving,
                    modifier = Modifier
                        .focusRequester(primaryFocusRequester)
                        .semantics { role = Role.Button }
                ) {
                    Text(stringResource(R.string.collections_editor_save))
                }
            }
        }
    }
}

fun collectionSourceKeys(sources: List<CollectionSource>): List<String> {
    val seen = HashMap<String, Int>()
    return sources.map { source ->
        val key = collectionSourceKey(source)
        val occurrence = seen.getOrDefault(key, 0)
        seen[key] = occurrence + 1
        if (occurrence == 0) key else "$key#$occurrence"
    }
}

fun collectionSourceKey(source: CollectionSource): String {
    return when (source) {
        is AddonCatalogCollectionSource -> "addon_${source.addonId}_${source.type}_${source.catalogId}_${source.genre.orEmpty()}"
        is com.nuvio.tv.domain.model.TmdbCollectionSource -> "tmdb_${source.sourceType}_${source.tmdbId}_${source.mediaType}_${source.sortBy}_${source.title}_${source.filters.hashCode()}"
    }
}

/** A card that toggles a setting. Without a [description] it is the compact title-only form. */
@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
internal fun SwitchCard(
    title: String,
    description: String?,
    checked: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Card(
        onClick = onClick,
        modifier = Modifier
            .fillMaxWidth()
            .then(modifier)
            .semantics {
                role = Role.Switch
                toggleableState = if (checked) ToggleableState.On else ToggleableState.Off
            },
        colors = CardDefaults.colors(
            containerColor = NuvioTheme.colors.BackgroundCard,
            focusedContainerColor = NuvioTheme.colors.FocusBackground
        ),
        border = CardDefaults.border(
            focusedBorder = Border(
                border = NuvioTheme.focusRing.border(NuvioTheme.spacing.xxs),
                shape = RoundedCornerShape(NuvioTheme.radii.md)
            )
        ),
        shape = CardDefaults.shape(RoundedCornerShape(NuvioTheme.radii.md)),
        scale = CardDefaults.scale(focusedScale = if (description != null) 1.02f else 1f)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .then(
                    if (description != null) {
                        Modifier.padding(20.dp)
                    } else {
                        Modifier.padding(horizontal = NuvioTheme.spacing.lg, vertical = 14.dp)
                    }
                ),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (description != null) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = title,
                        style = MaterialTheme.typography.titleMedium.copy(textDirection = TextDirection.Content),
                        color = NuvioTheme.colors.TextPrimary,
                    )
                    Spacer(modifier = Modifier.height(NuvioTheme.spacing.xs))
                    Text(
                        text = description,
                        style = MaterialTheme.typography.bodySmall,
                        color = NuvioTheme.colors.TextSecondary
                    )
                }
                Spacer(modifier = Modifier.width(NuvioTheme.spacing.md))
            } else {
                Text(title, style = MaterialTheme.typography.bodyLarge, color = NuvioTheme.colors.TextPrimary)
            }
            Switch(
                checked = checked,
                onCheckedChange = null,
                colors = SwitchDefaults.colors(
                    checkedThumbColor = NuvioTheme.colors.Secondary,
                    checkedTrackColor = NuvioTheme.colors.Secondary.copy(alpha = 0.3f),
                    uncheckedThumbColor = NuvioTheme.colors.TextSecondary,
                    uncheckedTrackColor = NuvioTheme.colors.BackgroundCard
                )
            )
        }
    }
}

/** One choice of a segmented row. */
@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
internal fun OptionButton(
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    label: String
) {
    val isSelected = selected
    Button(
        onClick = onClick,
        modifier = modifier.semantics {
            role = Role.RadioButton
            this.selected = isSelected
        },
        colors = ButtonDefaults.colors(
            containerColor = if (isSelected) NuvioTheme.colors.Secondary.copy(alpha = 0.3f) else NuvioTheme.colors.BackgroundCard,
            contentColor = if (isSelected) NuvioTheme.colors.Secondary else NuvioTheme.colors.TextSecondary,
            focusedContainerColor = NuvioTheme.colors.FocusBackground,
            focusedContentColor = NuvioTheme.colors.Primary
        ),
        border = ButtonDefaults.border(
            border = if (isSelected) Border(
                border = BorderStroke(NuvioTheme.spacing.xxs, NuvioTheme.colors.Secondary),
                shape = RoundedCornerShape(NuvioTheme.radii.md)
            ) else Border.None,
            focusedBorder = Border(
                border = NuvioTheme.focusRing.border(NuvioTheme.spacing.xxs),
                shape = RoundedCornerShape(NuvioTheme.radii.md)
            )
        ),
        shape = ButtonDefaults.shape(RoundedCornerShape(NuvioTheme.radii.md))
    ) {
        Text(label)
    }
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun RowActionButton(
    onClick: () -> Unit,
    enabled: Boolean,
    modifier: Modifier = Modifier,
    containerColor: Color = NuvioTheme.colors.BackgroundCard,
    contentColor: Color = NuvioTheme.colors.TextSecondary,
    focusedContainerColor: Color = NuvioTheme.colors.FocusBackground,
    focusedContentColor: Color = NuvioTheme.colors.Primary,
    content: @Composable RowScope.() -> Unit
) {
    Button(
        onClick = onClick,
        enabled = enabled,
        modifier = modifier,
        colors = ButtonDefaults.colors(
            containerColor = containerColor,
            contentColor = contentColor,
            focusedContainerColor = focusedContainerColor,
            focusedContentColor = focusedContentColor
        ),
        border = ButtonDefaults.border(
            focusedBorder = Border(
                border = NuvioTheme.focusRing.border(NuvioTheme.spacing.xxs),
                shape = RoundedCornerShape(NuvioTheme.radii.md)
            ),
            focusedDisabledBorder = tvReorderDisabledFocusBorder(RoundedCornerShape(NuvioTheme.radii.md))
        ),
        shape = ButtonDefaults.shape(RoundedCornerShape(NuvioTheme.radii.md)),
        content = content
    )
}

/** Starts a move, or confirms it while [isMoving]. */
@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
internal fun ReorderButton(
    isMoving: Boolean,
    enabled: Boolean,
    onStartMove: () -> Unit,
    onConfirmMove: () -> Unit
) {
    RowActionButton(
        onClick = if (isMoving) onConfirmMove else onStartMove,
        enabled = enabled,
        containerColor = if (isMoving) NuvioTheme.colors.Secondary else NuvioTheme.colors.BackgroundCard,
        contentColor = if (isMoving) NuvioTheme.colors.OnSecondary else NuvioTheme.colors.TextSecondary,
        focusedContainerColor = if (isMoving) NuvioTheme.colors.SecondaryVariant else NuvioTheme.colors.FocusBackground,
        focusedContentColor = if (isMoving) NuvioTheme.colors.OnSecondary else NuvioTheme.colors.Primary
    ) {
        Icon(
            imageVector = Icons.Default.Reorder,
            contentDescription = stringResource(R.string.cd_reorder)
        )
    }
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
internal fun ReorderEditDeleteButtons(
    isMoving: Boolean,
    canMove: Boolean,
    actionsEnabled: Boolean,
    editFocusRequester: FocusRequester?,
    deleteFocusRequester: FocusRequester?,
    onEdit: () -> Unit,
    onDelete: () -> Unit,
    onStartMove: () -> Unit,
    onConfirmMove: () -> Unit
) {
    Row(
        horizontalArrangement = Arrangement.spacedBy(NuvioTheme.spacing.sm),
        modifier = Modifier.trapHorizontalFocus()
    ) {
        ReorderButton(
            isMoving = isMoving,
            enabled = isMoving || (canMove && actionsEnabled),
            onStartMove = onStartMove,
            onConfirmMove = onConfirmMove
        )
        RowActionButton(
            onClick = onEdit,
            enabled = actionsEnabled && !isMoving,
            modifier = if (editFocusRequester != null) Modifier.focusRequester(editFocusRequester) else Modifier
        ) {
            Icon(Icons.Default.Edit, stringResource(R.string.cd_edit))
        }
        RowActionButton(
            onClick = onDelete,
            enabled = actionsEnabled && !isMoving,
            modifier = if (deleteFocusRequester != null) Modifier.focusRequester(deleteFocusRequester) else Modifier,
            focusedContentColor = NuvioTheme.colors.Error
        ) {
            Icon(Icons.Default.Delete, stringResource(R.string.cd_delete))
        }
    }
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
internal fun DeleteConfirmDialog(
    title: String,
    subtitle: String,
    confirmLabel: String,
    cancelFocusRequester: FocusRequester,
    onDismiss: () -> Unit,
    onDelete: () -> Unit
) {
    NuvioDialog(
        onDismiss = onDismiss,
        title = title,
        subtitle = subtitle,
        suppressFirstKeyUp = false
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(NuvioTheme.spacing.md, Alignment.End)
        ) {
            Button(
                onClick = onDismiss,
                modifier = Modifier
                    .focusRequester(cancelFocusRequester)
                    .semantics { role = Role.Button }
            ) {
                Text(stringResource(R.string.collections_cancel))
            }
            Button(
                onClick = onDelete,
                modifier = Modifier.semantics { role = Role.Button }
            ) {
                Text(confirmLabel)
            }
        }
    }
}
