package com.nuvio.tv.ui.screens.profile

import com.nuvio.tv.ui.util.towardEnd
import com.nuvio.tv.ui.util.isRtlLayout
import androidx.tv.material3.MaterialTheme
import com.nuvio.tv.ui.theme.NuvioPrimitives
import com.nuvio.tv.ui.util.contentTextDirection
import com.nuvio.tv.ui.theme.NuvioMotion

import com.nuvio.tv.ui.theme.NuvioTheme
import com.nuvio.tv.ui.theme.ThemeColors
import com.nuvio.tv.ui.theme.brandWordmarkResource
import com.nuvio.tv.ui.theme.createFocusRingStyle

import android.view.KeyEvent as AndroidKeyEvent
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.focusable
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.tv.material3.Border
import androidx.tv.material3.Button
import androidx.tv.material3.ButtonDefaults
import androidx.tv.material3.Card
import androidx.tv.material3.CardDefaults
import androidx.tv.material3.Text
import androidx.compose.ui.res.stringResource
import com.nuvio.tv.R
import com.nuvio.tv.domain.model.PROFILE_AVATAR_COLORS
import com.nuvio.tv.domain.model.UserProfile
import com.nuvio.tv.ui.components.MemberBrandWordmark
import com.nuvio.tv.ui.components.NuvioDialog
import com.nuvio.tv.ui.components.ProfileAvatarCircle
import com.nuvio.tv.ui.util.rememberLongPressKeyTracker
import kotlinx.coroutines.delay

private object ProfileSelectionSpacing {
    val ScreenPaddingHorizontal = NuvioTheme.spacing.huge
    val ScreenPaddingVertical = NuvioTheme.spacing.xxxl
    val LogoHeight = 44.dp
    val LogoToHeading = 28.dp
    val HeadingToSubheading = NuvioTheme.spacing.md
    val GridItemGap = 28.dp
    val CompactGridItemGap = NuvioTheme.spacing.md
    val CardWidth = 152.dp
    val CompactCardWidth = 128.dp
    val CardPaddingHorizontal = 10.dp
    val CardPaddingVertical = NuvioTheme.spacing.sm
    val AvatarContainer = 126.dp
    val CompactAvatarContainer = 104.dp
    val CompactAvatarSize = 82.dp
    val CompactFocusedAvatarSize = 88.dp
    val CompactOuterAvatarSize = 98.dp
    val CompactFocusedOuterAvatarSize = 104.dp
    val AvatarToName = NuvioTheme.spacing.md
    val CompactAvatarToName = 10.dp
    val NameToMeta = NuvioTheme.spacing.sm
    val MetaSlotHeight = NuvioTheme.spacing.lg
    val EditorPanelMaxWidth = 980.dp
    val EditorPanelGap = 28.dp
    val EditorPreviewWidth = 280.dp
    val EditorPreviewAvatarSize = 112.dp
    val EditorFieldRadius = 14.dp
    val EditorPreviewTopOffset = 28.dp
    val EditorDividerHeight = 320.dp
    val EditorDividerSpacing = 18.dp
}

private val ProfileCardFocusEasing = CubicBezierEasing(0.22f, 1f, 0.36f, 1f)

enum class ProfileSelectionMode {
    Selection,
    Management
}

@Composable
fun ProfileSelectionScreen(
    onProfileSelected: () -> Unit,
    onProfileClicked: () -> Unit = {},
    onProfileSelectionFailed: () -> Unit = {},
    onProfileFocusChanged: ((colorHex: String?, backgroundUrl: String?, memoryCacheKey: String?) -> Unit)? = null,
    onProfileThemeFocused: ((com.nuvio.tv.domain.model.AppTheme?) -> Unit)? = null,
    screenMode: ProfileSelectionMode = ProfileSelectionMode.Selection,
    onBackPress: (() -> Unit)? = null,
    viewModel: ProfileSelectionViewModel = hiltViewModel()
) {
    val context = LocalContext.current
    val profiles by viewModel.profiles.collectAsState()
    val activeProfileId by viewModel.activeProfileId.collectAsState()
    val isCreating by viewModel.isCreating.collectAsState()
    val isSaving by viewModel.isSaving.collectAsState()
    val isCopyingSettings by viewModel.isCopyingSettings.collectAsState()
    var focusedAvatarColor by remember { mutableStateOf(NuvioPrimitives.blue500) }
    var focusedProfileId by remember { mutableStateOf<Int?>(null) }
    var showCreateProfile by remember { mutableStateOf(false) }
    val createOverlayVisibility = remember { MutableTransitionState(false) }
    createOverlayVisibility.targetState = showCreateProfile
    var longPressedProfile by remember { mutableStateOf<UserProfile?>(null) }
    var suppressOptionsDialogFirstKeyUp by remember { mutableStateOf(true) }
    var profileToDelete by remember { mutableStateOf<UserProfile?>(null) }
    var profileToEdit by remember { mutableStateOf<UserProfile?>(null) }
    var settingsCopyTarget by remember { mutableStateOf<UserProfile?>(null) }
    var settingsCopyError by remember { mutableStateOf<String?>(null) }
    var profileActionMessage by remember { mutableStateOf<String?>(null) }
    val onProfileFocusedChange = remember(onProfileFocusChanged, onProfileThemeFocused) {
        { profile: UserProfile? ->
            focusedProfileId = profile?.id
            focusedAvatarColor = profile?.avatarColorHex?.let(::parseProfileColor) ?: Color(0xFF555555)
            Unit
        }
    }
    val focusedProfile = profiles.firstOrNull { it.id == focusedProfileId }
    val profileThemes by viewModel.profileThemes.collectAsState()
    val focusedBrandWordmarkRes = remember(focusedProfileId, profileThemes) {
        val pid = focusedProfileId ?: return@remember null
        val theme = profileThemes[pid]
        theme?.brandWordmarkResource
    }
    val selectProfile: (Int) -> Unit = { profileId ->
        if (!viewModel.isSelectingProfile) {
            onProfileClicked()
            viewModel.selectProfile(
                id = profileId,
                onComplete = onProfileSelected,
                onFailure = {
                    onProfileSelectionFailed()
                    profileActionMessage = context.getString(R.string.account_error_generic_retry)
                }
            )
        }
    }
    val isManagementMode = screenMode == ProfileSelectionMode.Management
    val screenTitle = if (isManagementMode) {
        stringResource(R.string.profile_manage_title)
    } else {
        stringResource(R.string.profile_selection_title)
    }
    val screenSubtitle = if (isManagementMode) {
        stringResource(R.string.profile_manage_subtitle)
    } else {
        stringResource(R.string.profile_selection_subtitle)
    }
    val screenHint = if (isManagementMode) {
        stringResource(R.string.profile_manage_hint)
    } else {
        stringResource(R.string.profile_selection_hint)
    }

    if (onBackPress != null) {
        BackHandler(onBack = onBackPress)
    }

    LaunchedEffect(profiles, activeProfileId) {
        val targetProfile = profiles.firstOrNull { it.id == focusedProfileId }
            ?: profiles.firstOrNull { it.id == activeProfileId }
            ?: profiles.firstOrNull()
        targetProfile?.let { profile ->
            focusedProfileId = profile.id
            focusedAvatarColor = parseProfileColor(profile.avatarColorHex)
        }
    }

    Box(modifier = Modifier.fillMaxSize()) {
        // Keep the splash colour in sync with whichever profile is focused
        // so the splash matches after the user clicks. Profiles have no background image.
        LaunchedEffect(focusedProfile?.avatarColorHex) {
            onProfileFocusChanged?.invoke(focusedProfile?.avatarColorHex, null, null)
        }

        LaunchedEffect(focusedProfileId, profileThemes) {
            val theme = focusedProfileId?.let { profileThemes[it] }
            onProfileThemeFocused?.invoke(theme)
        }

        ProfileSelectionBackground(focusedAvatarColor = focusedAvatarColor)

        ProfileSelectionMainContent(
            screenTitle = screenTitle,
            screenSubtitle = screenSubtitle,
            screenHint = screenHint,
            isManagementMode = isManagementMode,
            enabled = !createOverlayVisibility.currentState &&
                !createOverlayVisibility.targetState && profileToEdit == null,
            profiles = profiles,
            activeProfileId = activeProfileId,
            canAddProfile = viewModel.canAddProfile,
            brandWordmarkRes = focusedBrandWordmarkRes,
            profileThemes = profileThemes,
            onProfileFocused = onProfileFocusedChange,
            onProfileSelected = { profile ->
                if (isManagementMode) {
                    suppressOptionsDialogFirstKeyUp = false
                    longPressedProfile = profile
                } else {
                    selectProfile(profile.id)
                }
            },
            onProfileLongPress = { profile ->
                suppressOptionsDialogFirstKeyUp = true
                longPressedProfile = profile
            },
            onAddProfileClick = { showCreateProfile = true }
        )

        // Create Profile Overlay
        AnimatedVisibility(
            visibleState = createOverlayVisibility,
            enter = fadeIn(tween(200)),
            exit = fadeOut(tween(150))
        ) {
            CreateProfileOverlay(
                profiles = profiles,
                isCreating = isCreating,
                onDismiss = { if (!isCreating) showCreateProfile = false },
                onCreateProfile = { name, colorHex, copyFromProfileId, copyProviderCredentials ->
                    viewModel.createProfile(
                        name = name,
                        avatarColorHex = colorHex,
                        copyFromProfileId = copyFromProfileId,
                        copyProviderCredentials = copyProviderCredentials
                    ) { result ->
                        when (result) {
                            is CreateProfileResult.Created -> {
                                showCreateProfile = false
                                val sourceName = profiles.firstOrNull { it.id == copyFromProfileId }?.name
                                if (result.settingsCopyResult?.isSuccess == true && sourceName != null) {
                                    profileActionMessage = context.getString(
                                        R.string.profile_copy_settings_created_success,
                                        sourceName
                                    )
                                } else if (result.settingsCopyResult?.isFailure == true) {
                                    profileActionMessage = context.getString(
                                        R.string.profile_copy_settings_created_error
                                    )
                                }
                            }
                            CreateProfileResult.Failed -> {
                                profileActionMessage = context.getString(R.string.profile_create_error)
                            }
                        }
                    }
                }
            )
        }

        // Edit Profile Overlay
        profileToEdit?.let { profile ->
            EditProfileOverlay(
                profile = profile,
                isSaving = isSaving,
                onDismiss = { profileToEdit = null },
                onSaveProfile = { updated ->
                    viewModel.updateProfile(updated)
                    profileToEdit = null
                }
            )
        }

        LaunchedEffect(profileActionMessage) {
            if (profileActionMessage != null) {
                delay(2600)
                profileActionMessage = null
            }
        }

        AnimatedVisibility(
            visible = profileActionMessage != null,
            enter = fadeIn(tween(NuvioMotion.tokens.durations.fast)),
            exit = fadeOut(tween(NuvioMotion.tokens.durations.fast)),
            modifier = Modifier.align(Alignment.BottomCenter)
        ) {
            profileActionMessage?.let { message ->
                Box(
                    modifier = Modifier
                        .padding(bottom = 34.dp)
                        .clip(RoundedCornerShape(999.dp))
                        .background(Color.Black.copy(alpha = 0.78f))
                        .border(
                            width = NuvioTheme.spacing.hairline,
                            color = Color.White.copy(alpha = 0.14f),
                            shape = RoundedCornerShape(999.dp)
                        )
                        .padding(horizontal = NuvioTheme.spacing.xl, vertical = 14.dp)
                ) {
                    Text(
                        text = message,
                        color = NuvioTheme.colors.TextPrimary,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Medium
                    )
                }
            }
        }

        // Long-press options dialog (Edit / Delete)
        longPressedProfile?.let { profile ->
            val primaryDialogFocusRequester = remember(profile.id) { FocusRequester() }
            LaunchedEffect(profile.id) {
                repeat(2) { withFrameNanos { } }
                runCatching { primaryDialogFocusRequester.requestFocus() }
            }
            NuvioDialog(
                onDismiss = { longPressedProfile = null },
                title = stringResource(R.string.profile_selection_options_title),
                width = 360.dp,
                suppressFirstKeyUp = suppressOptionsDialogFirstKeyUp
            ) {
                Button(
                    onClick = {
                        longPressedProfile = null
                        profileToEdit = profile
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .focusRequester(primaryDialogFocusRequester),
                    colors = ButtonDefaults.colors(
                        containerColor = NuvioTheme.colors.BackgroundCard,
                        contentColor = NuvioTheme.colors.TextPrimary
                    )
                ) {
                    Text(stringResource(R.string.profile_edit_label))
                }

                if (profiles.size > 1) {
                    Button(
                        onClick = {
                            longPressedProfile = null
                            settingsCopyError = null
                            settingsCopyTarget = profile
                        },
                        modifier = Modifier.fillMaxWidth(),
                        colors = ButtonDefaults.colors(
                            containerColor = NuvioTheme.colors.BackgroundCard,
                            contentColor = NuvioTheme.colors.TextPrimary
                        )
                    ) {
                        Text(stringResource(R.string.profile_copy_settings_label))
                    }
                }

                if (!profile.isPrimary) {
                    Button(
                        onClick = {
                            longPressedProfile = null
                            profileToDelete = profile
                        },
                        modifier = Modifier.fillMaxWidth(),
                        colors = ButtonDefaults.colors(
                            containerColor = Color(0xFF4A2323),
                            contentColor = NuvioTheme.colors.TextPrimary
                        )
                    ) {
                        Text(stringResource(R.string.profile_delete))
                    }
                }
            }
        }

        settingsCopyTarget?.let { targetProfile ->
            CopyProfileSettingsDialog(
                profiles = profiles,
                targetProfile = targetProfile,
                isCopying = isCopyingSettings,
                errorMessage = settingsCopyError,
                onDismiss = {
                    settingsCopyError = null
                    settingsCopyTarget = null
                },
                onCopy = { sourceProfileId, copyProviderCredentials ->
                    settingsCopyError = null
                    val sourceName = profiles.firstOrNull { it.id == sourceProfileId }?.name.orEmpty()
                    viewModel.copyProfileSettings(
                        sourceProfileId = sourceProfileId,
                        targetProfileId = targetProfile.id,
                        copyProviderCredentials = copyProviderCredentials
                    ) { result ->
                        if (result.isSuccess) {
                            settingsCopyTarget = null
                            profileActionMessage = context.getString(
                                R.string.profile_copy_settings_success,
                                sourceName,
                                targetProfile.name
                            )
                        } else {
                            settingsCopyError = context.getString(R.string.profile_copy_settings_error)
                        }
                    }
                }
            )
        }

        // Delete confirmation dialog
        profileToDelete?.let { profile ->
            val primaryDialogFocusRequester = remember(profile.id) { FocusRequester() }
            LaunchedEffect(profile.id) {
                repeat(2) { withFrameNanos { } }
                runCatching { primaryDialogFocusRequester.requestFocus() }
            }
            NuvioDialog(
                onDismiss = { profileToDelete = null },
                title = stringResource(R.string.profile_delete_confirm_title),
                subtitle = stringResource(R.string.profile_delete_confirm_subtitle),
                width = 420.dp,
                suppressFirstKeyUp = false
            ) {
                Button(
                    onClick = {
                        viewModel.deleteProfile(profile.id)
                        profileToDelete = null
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .focusRequester(primaryDialogFocusRequester),
                    colors = ButtonDefaults.colors(
                        containerColor = Color(0xFF4A2323),
                        contentColor = NuvioTheme.colors.TextPrimary
                    )
                ) {
                    Text(stringResource(R.string.profile_delete_btn))
                }
            }
        }
    }
}

@Composable
private fun ProfileSelectionBackground(
    focusedAvatarColor: Color
) {
    val animatedAvatarColor by animateColorAsState(
        targetValue = focusedAvatarColor,
        animationSpec = tween(durationMillis = 520),
        label = "focusedAvatarColor"
    )
    // Use fixed dark colors so the gradient is consistent.
    // Otherwise, profile selector and splash screen needs to know about user template
    val baseBg = Color(0xFF121212)
    val baseBgElevated = NuvioPrimitives.neutral875
    val gradientTop = lerp(baseBgElevated, animatedAvatarColor, 0.3f)
    val gradientMid = lerp(baseBg, animatedAvatarColor, 0.14f)
    val halfFadeStrong = animatedAvatarColor.copy(alpha = 0.26f)
    val halfFadeSoft = animatedAvatarColor.copy(alpha = 0.08f)

    Box(
        modifier = Modifier
            .fillMaxSize()
            .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
            .background(
                brush = Brush.verticalGradient(
                    colorStops = arrayOf(
                        0f to gradientTop,
                        0.42f to gradientMid,
                        1f to baseBg
                    )
                )
            )
            .background(
                brush = Brush.horizontalGradient(
                    colorStops = arrayOf(
                        0f to halfFadeStrong,
                        0.45f to halfFadeSoft,
                        0.72f to Color.Transparent,
                        1f to Color.Transparent
                    )
                )
            )
    )
}

@Composable
private fun ProfileSelectionMainContent(
    screenTitle: String,
    screenSubtitle: String,
    screenHint: String,
    isManagementMode: Boolean,
    enabled: Boolean,
    profiles: List<UserProfile>,
    activeProfileId: Int,
    canAddProfile: Boolean,
    brandWordmarkRes: Int? = null,
    profileThemes: Map<Int, com.nuvio.tv.domain.model.AppTheme> = emptyMap(),
    onProfileFocused: (UserProfile?) -> Unit,
    onProfileSelected: (UserProfile) -> Unit,
    onProfileLongPress: (UserProfile) -> Unit,
    onAddProfileClick: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(
                horizontal = ProfileSelectionSpacing.ScreenPaddingHorizontal,
                vertical = ProfileSelectionSpacing.ScreenPaddingVertical
            ),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        MemberBrandWordmark(
            height = ProfileSelectionSpacing.LogoHeight,
            contentDescription = stringResource(R.string.cd_nuvio_logo),
            drawableOverride = brandWordmarkRes
        )

        Spacer(modifier = Modifier.height(ProfileSelectionSpacing.LogoToHeading))

        Text(
            text = screenTitle,
            color = NuvioTheme.colors.TextPrimary,
            fontSize = 44.sp,
            fontWeight = FontWeight.Bold,
            letterSpacing = (-0.5).sp
        )

        Spacer(modifier = Modifier.height(ProfileSelectionSpacing.HeadingToSubheading))

        Text(
            text = screenSubtitle,
            color = NuvioTheme.colors.TextSecondary,
            fontSize = 18.sp,
            fontWeight = FontWeight.Medium
        )

        Spacer(modifier = Modifier.weight(1f, fill = true))

        ProfileGrid(
            profiles = profiles,
            activeProfileId = activeProfileId,
            isManagementMode = isManagementMode,
            enabled = enabled,
            canAddProfile = canAddProfile,
            profileThemes = profileThemes,
            onProfileFocused = onProfileFocused,
            onProfileSelected = onProfileSelected,
            onProfileLongPress = onProfileLongPress,
            onAddProfileClick = onAddProfileClick
        )

        Spacer(modifier = Modifier.weight(1f, fill = true))

        Text(
            text = screenHint,
            color = NuvioTheme.colors.TextTertiary.copy(alpha = 0.9f),
            fontSize = 14.sp,
            fontWeight = FontWeight.Medium
        )
    }
}

@Composable
internal fun ProfileGrid(
    profiles: List<UserProfile>,
    activeProfileId: Int,
    isManagementMode: Boolean,
    enabled: Boolean,
    canAddProfile: Boolean,
    profileThemes: Map<Int, com.nuvio.tv.domain.model.AppTheme> = emptyMap(),
    onProfileFocused: (UserProfile?) -> Unit,
    onProfileSelected: (UserProfile) -> Unit,
    onProfileLongPress: (UserProfile) -> Unit,
    onAddProfileClick: () -> Unit
) {
    val totalItems = profiles.size + if (canAddProfile) 1 else 0
    val initialFocusIndex = remember(profiles, activeProfileId, canAddProfile) {
        profiles.indexOfFirst { it.id == activeProfileId }
            .takeIf { it >= 0 }
            ?: if (profiles.isNotEmpty()) 0 else if (canAddProfile) 0 else -1
    }
    val focusRequesters = remember(totalItems) {
        List(totalItems) { FocusRequester() }
    }
    var lastFocusedIndex by remember { mutableStateOf<Int?>(null) }

    LaunchedEffect(totalItems, initialFocusIndex, isManagementMode, enabled) {
        repeat(2) { withFrameNanos { } }
        val focusIndex = lastFocusedIndex?.takeIf { it in focusRequesters.indices } ?: initialFocusIndex
        if (enabled && focusIndex in focusRequesters.indices) {
            runCatching { focusRequesters[focusIndex].requestFocus() }
        }
    }

    if (profiles.isEmpty() && !canAddProfile) {
        Text(
            text = stringResource(R.string.profile_selection_empty),
            color = NuvioTheme.colors.TextSecondary,
            fontSize = 18.sp,
            fontWeight = FontWeight.Medium
        )
    } else {
        BoxWithConstraints(
            modifier = Modifier.fillMaxWidth(),
            contentAlignment = Alignment.Center
        ) {
            val defaultGridWidth = profileGridWidth(
                itemCount = totalItems,
                cardWidth = ProfileSelectionSpacing.CardWidth,
                itemGap = ProfileSelectionSpacing.GridItemGap
            )
            val fullSizeTightGridWidth = profileGridWidth(
                itemCount = totalItems,
                cardWidth = ProfileSelectionSpacing.CardWidth,
                itemGap = ProfileSelectionSpacing.CompactGridItemGap
            )
            val useCompactCards = defaultGridWidth > maxWidth && fullSizeTightGridWidth > maxWidth
            val gridItemGap = if (defaultGridWidth > maxWidth) {
                ProfileSelectionSpacing.CompactGridItemGap
            } else {
                ProfileSelectionSpacing.GridItemGap
            }

            Row(
                horizontalArrangement = Arrangement.spacedBy(gridItemGap),
                verticalAlignment = Alignment.Top
            ) {
                profiles.forEachIndexed { index, profile ->
                    ProfileCard(
                        profile = profile,
                        focusRequester = focusRequesters[index],
                        enabled = enabled,
                        compact = useCompactCards,
                        profileTheme = profileThemes[profile.id],
                        onFocused = {
                            lastFocusedIndex = index
                            onProfileFocused(profile)
                        },
                        onClick = { onProfileSelected(profile) },
                        onLongPress = { onProfileLongPress(profile) }
                    )
                }
                if (canAddProfile) {
                    AddProfileCard(
                        focusRequester = focusRequesters[profiles.size],
                        enabled = enabled,
                        compact = useCompactCards,
                        onFocused = {
                            lastFocusedIndex = profiles.size
                            onProfileFocused(null)
                        },
                        onClick = onAddProfileClick
                    )
                }
            }
        }
    }
}

private fun profileGridWidth(
    itemCount: Int,
    cardWidth: Dp,
    itemGap: Dp
): Dp {
    if (itemCount <= 0) return 0.dp
    val gapCount = itemCount - 1
    return (cardWidth.value * itemCount + itemGap.value * gapCount).dp
}

@Composable
private fun ProfileCard(
    profile: UserProfile,
    focusRequester: FocusRequester,
    enabled: Boolean,
    compact: Boolean,
    profileTheme: com.nuvio.tv.domain.model.AppTheme? = null,
    onFocused: () -> Unit,
    onClick: () -> Unit,
    onLongPress: () -> Unit
) {
    var isFocused by remember { mutableStateOf(false) }
    var longPressTriggered by remember { mutableStateOf(false) }
    val longPressKeyTracker = rememberLongPressKeyTracker()
    val interactionSource = remember { MutableInteractionSource() }
    val focusProgress by animateFloatAsState(
        targetValue = if (isFocused) 1f else 0f,
        animationSpec = tween(durationMillis = 210, easing = ProfileCardFocusEasing),
        label = "profileFocusProgress"
    )
    val profileFocusRing = remember(profileTheme) {
        profileTheme?.let {
            createFocusRingStyle(ThemeColors.getColorPalette(it))
        }
    }
    val itemScale = 1f + (0.04f * focusProgress)
    val avatarSize = androidx.compose.ui.unit.lerp(
        if (compact) ProfileSelectionSpacing.CompactAvatarSize else 96.dp,
        if (compact) ProfileSelectionSpacing.CompactFocusedAvatarSize else 102.dp,
        focusProgress
    )
    val outerAvatarSize = androidx.compose.ui.unit.lerp(
        if (compact) ProfileSelectionSpacing.CompactOuterAvatarSize else 114.dp,
        if (compact) ProfileSelectionSpacing.CompactFocusedOuterAvatarSize else 122.dp,
        focusProgress
    )
    val ringWidth = androidx.compose.ui.unit.lerp(NuvioTheme.spacing.hairline, 3.dp, focusProgress)
    val nameColor = lerp(
        NuvioTheme.colors.TextSecondary,
        NuvioTheme.colors.TextPrimary,
        focusProgress
    )
    val nameWeight = if (isFocused) FontWeight.SemiBold else FontWeight.Medium

    Column(
        modifier = Modifier
            .width(
                if (compact) ProfileSelectionSpacing.CompactCardWidth
                else ProfileSelectionSpacing.CardWidth
            )
            .graphicsLayer {
                scaleX = itemScale
                scaleY = itemScale
            }
            .focusRequester(focusRequester)
            .focusProperties { canFocus = enabled }
            .onFocusChanged {
                isFocused = it.isFocused
                if (it.isFocused) onFocused()
            }
            .onPreviewKeyEvent { event ->
                val native = event.nativeKeyEvent
                if (native.action == AndroidKeyEvent.ACTION_DOWN) {
                    if (native.keyCode == AndroidKeyEvent.KEYCODE_MENU) {
                        longPressTriggered = true
                        onLongPress()
                        return@onPreviewKeyEvent true
                    }
                }
                if (longPressKeyTracker.handle(native, ::isProfileSelectKey) {
                        longPressTriggered = true
                        onLongPress()
                    }
                ) {
                    if (native.action == AndroidKeyEvent.ACTION_UP) {
                        longPressTriggered = false
                    }
                    return@onPreviewKeyEvent true
                }
                if (native.action == AndroidKeyEvent.ACTION_UP &&
                    longPressTriggered &&
                    (isProfileSelectKey(native.keyCode) || native.keyCode == AndroidKeyEvent.KEYCODE_MENU)
                ) {
                    longPressTriggered = false
                    return@onPreviewKeyEvent true
                }
                false
            }
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                enabled = enabled,
                onClick = onClick
            )
            .semantics { role = Role.Button }
            .padding(
                horizontal = ProfileSelectionSpacing.CardPaddingHorizontal,
                vertical = ProfileSelectionSpacing.CardPaddingVertical
            ),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Box(
            modifier = Modifier.size(
                if (compact) ProfileSelectionSpacing.CompactAvatarContainer
                else ProfileSelectionSpacing.AvatarContainer
            ),
            contentAlignment = Alignment.Center
        ) {
            Box(
                modifier = Modifier
                    .size(outerAvatarSize)
                    .clip(CircleShape)
                    .border(
                        width = NuvioTheme.spacing.hairline,
                        color = NuvioTheme.colors.Border.copy(alpha = 0.75f),
                        shape = CircleShape
                    )
                    .border(
                        border = (profileFocusRing ?: NuvioTheme.focusRing).border(ringWidth, focusProgress),
                        shape = CircleShape
                    ),
                contentAlignment = Alignment.Center
            ) {
                ProfileAvatarCircle(
                    name = profile.name,
                    colorHex = profile.avatarColorHex,
                    size = avatarSize
                )
            }

            if (profile.isPrimary) {
                Box(
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .offset(x = NuvioTheme.spacing.xxs, y = NuvioTheme.spacing.hairline)
                        .size(if (compact) 22.dp else 26.dp)
                        .clip(CircleShape)
                        .background(Color(0xFFFFB300), CircleShape)
                        .border(
                            width = NuvioTheme.spacing.xxs,
                            color = NuvioTheme.colors.Background,
                            shape = CircleShape
                        ),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = "\u2605",
                        color = Color.White,
                        fontSize = if (compact) 12.sp else 14.sp,
                        fontWeight = FontWeight.Bold,
                        textAlign = TextAlign.Center
                    )
                }
            }
        }

        Spacer(
            modifier = Modifier.height(
                if (compact) ProfileSelectionSpacing.CompactAvatarToName
                else ProfileSelectionSpacing.AvatarToName
            )
        )

        Text(
            text = profile.name,
            style = MaterialTheme.typography.labelLarge.copy(
                textDirection = profile.name.contentTextDirection()
            ),
            color = nameColor,
            fontSize = if (compact) 15.sp else 17.sp,
            fontWeight = nameWeight,
            textAlign = TextAlign.Center,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )

        Spacer(modifier = Modifier.height(ProfileSelectionSpacing.NameToMeta))

        Box(
            modifier = Modifier.height(ProfileSelectionSpacing.MetaSlotHeight),
            contentAlignment = Alignment.TopCenter
        ) {
            if (profile.isPrimary) {
                Text(
                    text = stringResource(R.string.profile_selection_primary_badge),
                    color = Color(0xFFFFB300),
                    fontSize = 11.sp,
                    fontWeight = FontWeight.SemiBold,
                    letterSpacing = 0.8.sp
                )
            }
        }
    }
}

private fun parseProfileColor(colorHex: String): Color {
    return runCatching { Color(android.graphics.Color.parseColor(colorHex)) }
        .getOrDefault(NuvioPrimitives.blue500)
}

@Composable
private fun AddProfileCard(
    focusRequester: FocusRequester,
    enabled: Boolean,
    compact: Boolean,
    onFocused: () -> Unit,
    onClick: () -> Unit
) {
    var isFocused by remember { mutableStateOf(false) }
    val interactionSource = remember { MutableInteractionSource() }
    val focusProgress by animateFloatAsState(
        targetValue = if (isFocused) 1f else 0f,
        animationSpec = tween(durationMillis = 210, easing = ProfileCardFocusEasing),
        label = "addFocusProgress"
    )
    val itemScale = 1f + (0.04f * focusProgress)
    val outerAvatarSize = androidx.compose.ui.unit.lerp(
        if (compact) ProfileSelectionSpacing.CompactOuterAvatarSize else 114.dp,
        if (compact) ProfileSelectionSpacing.CompactFocusedOuterAvatarSize else 122.dp,
        focusProgress
    )
    val ringWidth = androidx.compose.ui.unit.lerp(NuvioTheme.spacing.hairline, 3.dp, focusProgress)
    val nameColor = lerp(
        NuvioTheme.colors.TextTertiary,
        NuvioTheme.colors.TextPrimary,
        focusProgress
    )
    val plusColor = lerp(
        NuvioTheme.colors.TextTertiary,
        Color.White,
        focusProgress
    )
    val addBackgroundColor = lerp(
        Color.White.copy(alpha = 0.06f),
        Color.White.copy(alpha = 0.12f),
        focusProgress
    )

    Column(
        modifier = Modifier
            .width(
                if (compact) ProfileSelectionSpacing.CompactCardWidth
                else ProfileSelectionSpacing.CardWidth
            )
            .graphicsLayer {
                scaleX = itemScale
                scaleY = itemScale
            }
            .focusRequester(focusRequester)
            .focusProperties { canFocus = enabled }
            .onFocusChanged {
                isFocused = it.isFocused
                if (it.isFocused) onFocused()
            }
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                enabled = enabled,
                onClick = onClick
            )
            .semantics { role = Role.Button }
            .padding(
                horizontal = ProfileSelectionSpacing.CardPaddingHorizontal,
                vertical = ProfileSelectionSpacing.CardPaddingVertical
            ),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Box(
            modifier = Modifier.size(
                if (compact) ProfileSelectionSpacing.CompactAvatarContainer
                else ProfileSelectionSpacing.AvatarContainer
            ),
            contentAlignment = Alignment.Center
        ) {
            Box(
                modifier = Modifier
                    .size(outerAvatarSize)
                    .clip(CircleShape)
                    .border(
                        width = NuvioTheme.spacing.hairline,
                        color = NuvioTheme.colors.Border.copy(alpha = 0.5f),
                        shape = CircleShape
                    )
                    .border(
                        border = NuvioTheme.focusRing.border(ringWidth, focusProgress),
                        shape = CircleShape
                    )
                    .background(addBackgroundColor, CircleShape),
                contentAlignment = Alignment.Center
            ) {
                Box(
                    modifier = Modifier.size(if (compact) 30.dp else 34.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Box(
                        modifier = Modifier
                            .width(if (compact) 22.dp else 26.dp)
                            .height(3.dp)
                            .clip(RoundedCornerShape(999.dp))
                            .background(plusColor)
                    )
                    Box(
                        modifier = Modifier
                            .width(3.dp)
                            .height(if (compact) 22.dp else 26.dp)
                            .clip(RoundedCornerShape(999.dp))
                            .background(plusColor)
                    )
                }
            }
        }

        Spacer(
            modifier = Modifier.height(
                if (compact) ProfileSelectionSpacing.CompactAvatarToName
                else ProfileSelectionSpacing.AvatarToName
            )
        )

        Text(
            text = stringResource(R.string.profile_add_new),
            color = nameColor,
            fontSize = if (compact) 15.sp else 17.sp,
            fontWeight = if (isFocused) FontWeight.SemiBold else FontWeight.Medium,
            textAlign = TextAlign.Center,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )

        Spacer(modifier = Modifier.height(ProfileSelectionSpacing.NameToMeta))
        Box(modifier = Modifier.height(ProfileSelectionSpacing.MetaSlotHeight))
    }
}

@Composable
internal fun CreateProfileOverlay(
    profiles: List<UserProfile>,
    isCreating: Boolean,
    onDismiss: () -> Unit,
    onCreateProfile: (
        name: String,
        colorHex: String,
        copyFromProfileId: Int?,
        copyProviderCredentials: Boolean
    ) -> Unit
) {
    BackHandler(onBack = onDismiss)

    var profileName by remember { mutableStateOf("") }
    var selectedColorHex by remember { mutableStateOf("#1E88E5") }
    var selectedCopySourceId by remember { mutableStateOf<Int?>(null) }
    var copyProviderCredentials by remember { mutableStateOf(false) }
    var showSettingsSourceDialog by remember { mutableStateOf(false) }
    val nameFocusRequester = remember { FocusRequester() }
    val settingsFocusRequester = remember { FocusRequester() }
    val colorFocusRequester = remember { FocusRequester() }
    var leftPanelFocusRequester by remember { mutableStateOf(nameFocusRequester) }

    LaunchedEffect(Unit) {
        repeat(2) { withFrameNanos { } }
        runCatching { nameFocusRequester.requestFocus() }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = 0.85f))
            .onPreviewKeyEvent { event ->
                val native = event.nativeKeyEvent
                if (native.action == AndroidKeyEvent.ACTION_UP &&
                    native.keyCode == AndroidKeyEvent.KEYCODE_BACK
                ) {
                    onDismiss()
                    true
                } else {
                    false
                }
            }
            .pointerInput(Unit) {
                detectTapGestures { onDismiss() }
            },
        contentAlignment = Alignment.Center
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth(0.92f)
                .widthIn(max = ProfileSelectionSpacing.EditorPanelMaxWidth)
                .clip(RoundedCornerShape(20.dp))
                .background(NuvioTheme.colors.BackgroundElevated)
                .border(NuvioTheme.spacing.hairline, NuvioTheme.colors.Border, RoundedCornerShape(20.dp))
                .pointerInput(Unit) { detectTapGestures { } }
                .padding(NuvioTheme.spacing.xxl),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            // Header row: title left, create button right
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = NuvioTheme.spacing.xl),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = stringResource(R.string.profile_create_title),
                    color = Color.White,
                    fontSize = 26.sp,
                    fontWeight = FontWeight.Bold
                )
                Row(horizontalArrangement = Arrangement.spacedBy(NuvioTheme.spacing.md)) {
                    OverlayButton(
                        text = stringResource(R.string.profile_cancel),
                        isPrimary = false,
                        enabled = !isCreating,
                        onClick = onDismiss
                    )
                    OverlayButton(
                        text = if (isCreating) stringResource(R.string.profile_creating)
                               else stringResource(R.string.profile_create_btn),
                        isPrimary = true,
                        enabled = profileName.isNotBlank() && !isCreating,
                        onClick = {
                            onCreateProfile(
                                profileName,
                                selectedColorHex,
                                selectedCopySourceId,
                                copyProviderCredentials
                            )
                        }
                    )
                }
            }

            Spacer(modifier = Modifier.height(NuvioTheme.spacing.xl))

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 360.dp),
                verticalAlignment = Alignment.Top
            ) {
                Column(
                    modifier = Modifier
                        .width(ProfileSelectionSpacing.EditorPreviewWidth)
                        .padding(
                            start = NuvioTheme.spacing.xl,
                            top = NuvioTheme.spacing.md,
                            end = NuvioTheme.spacing.xl,
                            bottom = NuvioTheme.spacing.md
                        ),
                    verticalArrangement = Arrangement.spacedBy(NuvioTheme.spacing.md),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    ProfileAvatarCircle(
                        name = profileName.ifEmpty { "?" },
                        colorHex = selectedColorHex,
                        size = ProfileSelectionSpacing.EditorPreviewAvatarSize
                    )

                    Text(
                        text = profileName.ifBlank { stringResource(R.string.profile_name_placeholder) },
                        style = MaterialTheme.typography.labelLarge.copy(
                            textDirection = profileName.contentTextDirection()
                        ),
                        color = if (profileName.isBlank()) NuvioTheme.colors.TextSecondary else NuvioTheme.colors.TextPrimary,
                        fontSize = 22.sp,
                        fontWeight = FontWeight.Bold,
                        textAlign = TextAlign.Center,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )

                    ProfileNameField(
                        value = profileName,
                        onValueChange = { if (it.length <= 20) profileName = it },
                        focusRequester = nameFocusRequester,
                        rightFocusRequester = colorFocusRequester,
                        onFocused = { leftPanelFocusRequester = nameFocusRequester }
                    )

                    val selectedCopySource = profiles.firstOrNull { it.id == selectedCopySourceId }
                    OverlayButton(
                        text = if (selectedCopySource == null) {
                            stringResource(R.string.profile_copy_settings_create_fresh)
                        } else {
                            stringResource(
                                R.string.profile_copy_settings_create_source,
                                selectedCopySource.name
                            )
                        },
                        isPrimary = false,
                        modifier = Modifier
                            .fillMaxWidth()
                            .focusRequester(settingsFocusRequester)
                            .focusProperties { end = colorFocusRequester }
                            .onFocusChanged {
                                if (it.isFocused) leftPanelFocusRequester = settingsFocusRequester
                            },
                        enabled = !isCreating,
                        onClick = { showSettingsSourceDialog = true }
                    )

                }

                Spacer(modifier = Modifier.width(ProfileSelectionSpacing.EditorDividerSpacing))
                EditorSectionDivider()
                Spacer(modifier = Modifier.width(ProfileSelectionSpacing.EditorDividerSpacing))

                ProfileColorPicker(
                    selectedColorHex = selectedColorHex,
                    onColorSelected = { selectedColorHex = it },
                    entryFocusRequester = colorFocusRequester,
                    leftFocusRequester = if (isCreating) nameFocusRequester else leftPanelFocusRequester,
                    modifier = Modifier
                        .weight(1f)
                        .padding(top = ProfileSelectionSpacing.EditorPreviewTopOffset)
                )
            }

            Spacer(modifier = Modifier.height(NuvioTheme.spacing.xl))
        }
    }

    if (showSettingsSourceDialog) {
        ProfileSettingsSourceDialog(
            profiles = profiles,
            selectedSourceProfileId = selectedCopySourceId,
            copyProviderCredentials = copyProviderCredentials,
            onDismiss = { showSettingsSourceDialog = false },
            onConfirm = { sourceProfileId, shouldCopyProviderCredentials ->
                selectedCopySourceId = sourceProfileId
                copyProviderCredentials = shouldCopyProviderCredentials
                showSettingsSourceDialog = false
            }
        )
    }
}

@Composable
private fun ProfileColorPicker(
    selectedColorHex: String,
    onColorSelected: (String) -> Unit,
    entryFocusRequester: FocusRequester,
    leftFocusRequester: FocusRequester,
    modifier: Modifier = Modifier
) {
    val entryIndex = PROFILE_AVATAR_COLORS
        .indexOfFirst { it.equals(selectedColorHex, ignoreCase = true) }
        .coerceAtLeast(0)
    Column(
        modifier = modifier,
        verticalArrangement = Arrangement.spacedBy(NuvioTheme.spacing.lg)
    ) {
        Text(
            text = stringResource(R.string.profile_avatar_color),
            modifier = Modifier.fillMaxWidth(),
            color = NuvioTheme.colors.TextSecondary,
            fontSize = 13.sp,
            fontWeight = FontWeight.Medium,
            textAlign = TextAlign.Center
        )
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(14.dp, Alignment.CenterHorizontally),
            verticalAlignment = Alignment.CenterVertically
        ) {
            PROFILE_AVATAR_COLORS.forEachIndexed { index, colorHex ->
                ProfileColorSwatch(
                    colorHex = colorHex,
                    isSelected = colorHex.equals(selectedColorHex, ignoreCase = true),
                    onClick = { onColorSelected(colorHex) },
                    modifier = Modifier
                        .then(if (index == entryIndex) Modifier.focusRequester(entryFocusRequester) else Modifier)
                        .then(if (index == 0) Modifier.focusProperties { start = leftFocusRequester } else Modifier)
                )
            }
        }
    }
}

@Composable
private fun ProfileColorSwatch(
    colorHex: String,
    isSelected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val color = remember(colorHex) { parseProfileColor(colorHex) }
    val description = stringResource(R.string.cd_color_swatch, colorHex)
    Card(
        onClick = onClick,
        modifier = modifier
            .size(44.dp)
            .semantics {
                role = Role.RadioButton
                selected = isSelected
                contentDescription = description
            },
        colors = CardDefaults.colors(
            containerColor = color,
            focusedContainerColor = color
        ),
        border = CardDefaults.border(
            border = if (isSelected) {
                Border(border = BorderStroke(3.dp, Color.White), shape = CircleShape)
            } else {
                Border.None
            },
            focusedBorder = Border(border = BorderStroke(3.dp, Color.White), shape = CircleShape)
        ),
        shape = CardDefaults.shape(CircleShape),
        scale = CardDefaults.scale(focusedScale = 1.15f, pressedScale = 1f)
    ) { }
}

private fun isProfileSelectKey(keyCode: Int): Boolean {
    return keyCode == AndroidKeyEvent.KEYCODE_DPAD_CENTER ||
        keyCode == AndroidKeyEvent.KEYCODE_ENTER ||
        keyCode == AndroidKeyEvent.KEYCODE_NUMPAD_ENTER
}

@Composable
internal fun EditProfileOverlay(
    profile: UserProfile,
    isSaving: Boolean,
    onDismiss: () -> Unit,
    onSaveProfile: (UserProfile) -> Unit
) {
    BackHandler(onBack = onDismiss)

    var profileName by remember { mutableStateOf(profile.name) }
    var selectedColorHex by remember { mutableStateOf(profile.avatarColorHex) }
    val nameFocusRequester = remember { FocusRequester() }
    val cancelFocusRequester = remember { FocusRequester() }
    val colorFocusRequester = remember { FocusRequester() }
    var leftPanelFocusRequester by remember { mutableStateOf(nameFocusRequester) }

    LaunchedEffect(Unit) {
        repeat(2) { withFrameNanos { } }
        runCatching { nameFocusRequester.requestFocus() }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = 0.85f))
            .onPreviewKeyEvent { event ->
                val native = event.nativeKeyEvent
                if (native.action == AndroidKeyEvent.ACTION_UP &&
                    native.keyCode == AndroidKeyEvent.KEYCODE_BACK
                ) {
                    onDismiss()
                    true
                } else {
                    false
                }
            }
            .pointerInput(Unit) {
                detectTapGestures { onDismiss() }
            },
        contentAlignment = Alignment.Center
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth(0.92f)
                .widthIn(max = ProfileSelectionSpacing.EditorPanelMaxWidth)
                .clip(RoundedCornerShape(20.dp))
                .background(NuvioTheme.colors.BackgroundElevated)
                .border(NuvioTheme.spacing.hairline, NuvioTheme.colors.Border, RoundedCornerShape(20.dp))
                .pointerInput(Unit) { detectTapGestures { } }
                .padding(NuvioTheme.spacing.xxl),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            // Header row: title left, save button right
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = NuvioTheme.spacing.xl),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(NuvioTheme.spacing.xxs)) {
                    Text(
                        text = stringResource(R.string.profile_edit_header),
                        color = NuvioTheme.colors.TextSecondary,
                        fontSize = 16.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                    Text(
                        text = profile.name,
                        style = MaterialTheme.typography.labelLarge.copy(
                            textDirection = profile.name.contentTextDirection()
                        ),
                        color = Color.White,
                        fontSize = 30.sp,
                        fontWeight = FontWeight.Black
                    )
                }
                OverlayButton(
                    text = if (isSaving) stringResource(R.string.profile_saving)
                           else stringResource(R.string.profile_save),
                    isPrimary = true,
                    enabled = profileName.isNotBlank() && !isSaving,
                    onClick = {
                        onSaveProfile(
                            profile.copy(
                                name = profileName,
                                avatarColorHex = selectedColorHex
                            )
                        )
                    }
                )
            }

            Spacer(modifier = Modifier.height(NuvioTheme.spacing.xl))

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 360.dp),
                verticalAlignment = Alignment.Top
            ) {
                Column(
                    modifier = Modifier
                        .width(ProfileSelectionSpacing.EditorPreviewWidth)
                        .padding(start = NuvioTheme.spacing.xl, top = NuvioTheme.spacing.xl + ProfileSelectionSpacing.EditorPreviewTopOffset, end = NuvioTheme.spacing.xl, bottom = NuvioTheme.spacing.xl),
                    verticalArrangement = Arrangement.spacedBy(18.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    ProfileAvatarCircle(
                        name = profileName.ifEmpty { "?" },
                        colorHex = selectedColorHex,
                        size = ProfileSelectionSpacing.EditorPreviewAvatarSize
                    )

                    Text(
                        text = profileName.ifBlank { stringResource(R.string.profile_name_placeholder) },
                        style = MaterialTheme.typography.labelLarge.copy(
                            textDirection = profileName.contentTextDirection()
                        ),
                        color = if (profileName.isBlank()) NuvioTheme.colors.TextSecondary else NuvioTheme.colors.TextPrimary,
                        fontSize = 22.sp,
                        fontWeight = FontWeight.Bold,
                        textAlign = TextAlign.Center,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )

                    ProfileNameField(
                        value = profileName,
                        onValueChange = { if (it.length <= 20) profileName = it },
                        focusRequester = nameFocusRequester,
                        rightFocusRequester = colorFocusRequester,
                        onFocused = { leftPanelFocusRequester = nameFocusRequester }
                    )

                    OverlayButton(
                        text = stringResource(R.string.profile_cancel),
                        isPrimary = true,
                        modifier = Modifier
                            .fillMaxWidth()
                            .focusRequester(cancelFocusRequester)
                            .focusProperties { end = colorFocusRequester }
                            .onFocusChanged {
                                if (it.isFocused) leftPanelFocusRequester = cancelFocusRequester
                            },
                        onClick = onDismiss
                    )
                }

                Spacer(modifier = Modifier.width(ProfileSelectionSpacing.EditorDividerSpacing))
                EditorSectionDivider()
                Spacer(modifier = Modifier.width(ProfileSelectionSpacing.EditorDividerSpacing))

                ProfileColorPicker(
                    selectedColorHex = selectedColorHex,
                    onColorSelected = { selectedColorHex = it },
                    entryFocusRequester = colorFocusRequester,
                    leftFocusRequester = leftPanelFocusRequester,
                    modifier = Modifier
                        .weight(1f)
                        .padding(top = NuvioTheme.spacing.xl + ProfileSelectionSpacing.EditorPreviewTopOffset)
                )
            }

            Spacer(modifier = Modifier.height(NuvioTheme.spacing.xl))
        }
    }
}

@Composable
private fun EditorSectionDivider() {
    Box(
        modifier = Modifier
            .padding(top = ProfileSelectionSpacing.EditorPreviewTopOffset)
            .width(NuvioTheme.spacing.hairline)
            .height(ProfileSelectionSpacing.EditorDividerHeight)
            .background(NuvioTheme.colors.Border.copy(alpha = 0.9f))
    )
}

@Composable
private fun ProfileNameField(
    value: String,
    onValueChange: (String) -> Unit,
    focusRequester: FocusRequester,
    rightFocusRequester: FocusRequester? = null,
    onFocused: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    var isFocused by remember { mutableStateOf(false) }
    val focusManager = LocalFocusManager.current
    val isRtl = isRtlLayout()
    val moveToAvatarsKey = if (isRtl) AndroidKeyEvent.KEYCODE_DPAD_LEFT else AndroidKeyEvent.KEYCODE_DPAD_RIGHT
    val backgroundColor by animateColorAsState(
        targetValue = if (isFocused) NuvioTheme.colors.FocusBackground else Color.White.copy(alpha = 0.05f),
        animationSpec = tween(120),
        label = "profileNameBackground"
    )
    val borderWidth by animateDpAsState(
        targetValue = if (isFocused) NuvioTheme.spacing.xxs else NuvioTheme.spacing.hairline,
        animationSpec = tween(120),
        label = "profileNameBorderWidth"
    )

    Box(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(ProfileSelectionSpacing.EditorFieldRadius))
            .background(backgroundColor)
            .border(
                border = if (isFocused) {
                    NuvioTheme.focusRing.border(borderWidth)
                } else {
                    BorderStroke(borderWidth, NuvioTheme.colors.Border)
                },
                shape = RoundedCornerShape(ProfileSelectionSpacing.EditorFieldRadius)
            )
            .padding(horizontal = NuvioTheme.spacing.lg, vertical = 14.dp)
    ) {
        if (value.isEmpty()) {
            Text(
                text = stringResource(R.string.profile_name_placeholder),
                color = NuvioTheme.colors.TextTertiary,
                fontSize = 16.sp
            )
        }
        BasicTextField(
            value = value,
            onValueChange = onValueChange,
            modifier = Modifier
                .fillMaxWidth()
                .onPreviewKeyEvent { event ->
                    val native = event.nativeKeyEvent
                    if (rightFocusRequester != null &&
                        native.action == AndroidKeyEvent.ACTION_DOWN &&
                        native.keyCode == moveToAvatarsKey
                    ) {
                        rightFocusRequester.requestFocus()
                    } else {
                        false
                    }
                }
                .focusRequester(focusRequester)
                .focusProperties {
                    if (rightFocusRequester != null) end = rightFocusRequester
                }
                .onFocusChanged {
                    isFocused = it.isFocused
                    if (it.isFocused) onFocused()
                },
            textStyle = TextStyle(
                color = Color.White,
                fontSize = 16.sp,
                textDirection = TextDirection.Content
            ),
            singleLine = true,
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
            keyboardActions = KeyboardActions(
                onDone = {
                    focusManager.moveFocus(FocusDirection.Down)
                }
            ),
            cursorBrush = NuvioTheme.focusRing.brush()
        )
    }
}

@Composable
private fun OverlayButton(
    text: String,
    isPrimary: Boolean,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    onClick: () -> Unit
) {
    var isFocused by remember { mutableStateOf(false) }
    val interactionSource = remember { MutableInteractionSource() }

    val bgColor by animateColorAsState(
        targetValue = when {
            !enabled -> Color.White.copy(alpha = 0.04f)
            isPrimary && isFocused -> NuvioTheme.colors.SecondaryVariant
            isPrimary -> NuvioTheme.colors.Secondary
            isFocused -> NuvioTheme.colors.FocusBackground
            else -> Color.White.copy(alpha = 0.06f)
        },
        animationSpec = tween(120),
        label = "btnBg"
    )
    val borderColor by animateColorAsState(
        targetValue = when {
            !enabled -> NuvioTheme.colors.Border
            isFocused -> NuvioTheme.colors.FocusRing
            isPrimary -> NuvioTheme.colors.Secondary
            else -> NuvioTheme.colors.Border
        },
        animationSpec = tween(120),
        label = "btnBorder"
    )
    val borderWidth by animateDpAsState(
        targetValue = if (isFocused) NuvioTheme.spacing.xxs else NuvioTheme.spacing.hairline,
        animationSpec = tween(120),
        label = "btnBorderWidth"
    )
    val textColor = when {
        !enabled -> NuvioTheme.colors.TextSecondary
        isPrimary && isFocused -> NuvioTheme.colors.OnSecondaryVariant
        isFocused -> NuvioTheme.colors.FocusContent
        isPrimary -> NuvioTheme.colors.OnSecondary
        else -> NuvioTheme.colors.TextPrimary
    }

    Box(
        modifier = modifier
            .heightIn(min = 48.dp)
            .clip(RoundedCornerShape(NuvioTheme.radii.md))
            .background(bgColor)
            .border(
                border = if (isFocused && enabled) {
                    NuvioTheme.focusRing.border(borderWidth)
                } else {
                    BorderStroke(borderWidth, borderColor)
                },
                shape = RoundedCornerShape(NuvioTheme.radii.md)
            )
            .onFocusChanged { isFocused = it.isFocused }
            .focusable(enabled = enabled, interactionSource = interactionSource)
            .onPreviewKeyEvent { event ->
                val native = event.nativeKeyEvent
                if (enabled && native.action == AndroidKeyEvent.ACTION_UP && isProfileSelectKey(native.keyCode)) {
                    onClick()
                    true
                } else {
                    false
                }
            }
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                enabled = enabled,
                onClick = onClick
            )
            .semantics { role = Role.Button }
            .padding(horizontal = 28.dp, vertical = NuvioTheme.spacing.md),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = text,
            color = textColor,
            fontSize = 15.sp,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            textAlign = TextAlign.Center
        )
    }
}
