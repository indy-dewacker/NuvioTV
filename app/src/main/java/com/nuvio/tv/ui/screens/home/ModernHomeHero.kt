package com.nuvio.tv.ui.screens.home

import com.nuvio.tv.ui.theme.NuvioMotion

import com.nuvio.tv.ui.theme.NuvioTheme

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.tv.material3.MaterialTheme
import coil3.compose.AsyncImage
import coil3.request.ImageRequest
import coil3.request.crossfade
import com.nuvio.tv.ui.util.LocalRecompositionHighlighterEnabled
import com.nuvio.tv.ui.util.contentTextDirection
import com.nuvio.tv.ui.util.recompositionHighlighter
import coil3.request.transitionFactory
import kotlinx.coroutines.delay
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.coroutines.flow.first
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.unit.toSize
import com.nuvio.tv.R
import com.nuvio.tv.ui.screens.detail.formatMalScoreBadge
import androidx.compose.ui.res.stringResource
import coil3.request.transformations
import com.nuvio.tv.ui.components.AutoScrollingText
import com.nuvio.tv.ui.components.HeroAgeRatingStatusBadges
import com.nuvio.tv.ui.components.heroAgeRatingBadgeText
import com.nuvio.tv.ui.components.rememberHeroStatusBadgeText

private data class ModernHeroSecondaryMeta(
    val highlightText: String?,
    val ageRating: String?,
    val status: String?,
    val details: List<String>
)

internal data class HeroBackdropSlotPlan(
    val targetSlot: Int,
    val writeSlot: Int?,
    val snapBlendFirst: Float?,
    val targetBlend: Float,
    val isNoOp: Boolean = false
)

internal fun <T : Any> planHeroBackdropSlotTransition(
    activeSlot: Int,
    blend: Float,
    slotAModel: T?,
    slotBModel: T?,
    newModel: T,
    slotALoaded: Boolean = slotAModel != null,
    slotBLoaded: Boolean = slotBModel != null
): HeroBackdropSlotPlan {
    val activeModel = if (activeSlot == 0) slotAModel else slotBModel
    if (activeModel == newModel) {
        val targetBlend = if (activeSlot == 0) 0f else 1f
        return HeroBackdropSlotPlan(
            targetSlot = activeSlot,
            writeSlot = null,
            snapBlendFirst = null,
            targetBlend = targetBlend,
            isNoOp = blend == targetBlend
        )
    }

    val inactiveSlot = if (activeSlot == 0) 1 else 0
    val inactiveModel = if (inactiveSlot == 0) slotAModel else slotBModel
    if (inactiveModel == newModel) {
        return HeroBackdropSlotPlan(
            targetSlot = inactiveSlot,
            writeSlot = null,
            snapBlendFirst = null,
            targetBlend = if (inactiveSlot == 0) 0f else 1f
        )
    }

    val isMidFade = blend > 0f && blend < 1f
    val survivingSlot = if (isMidFade) {
        // When mid-fade, prefer keeping a non-null slot that has actually finished loading so
        // snapping never hides the only drawn image in favor of an unloaded or errored slot.
        val slotAReady = slotAModel != null && slotALoaded
        val slotBReady = slotBModel != null && slotBLoaded
        when {
            slotAReady && !slotBReady -> 0
            slotBReady && !slotAReady -> 1
            slotAModel != null && slotBModel == null -> 0
            slotBModel != null && slotAModel == null -> 1
            else -> if (blend < 0.5f) 0 else 1
        }
    } else {
        if (blend < 0.5f) 0 else 1
    }
    val targetSlot = if (survivingSlot == 0) 1 else 0
    return HeroBackdropSlotPlan(
        targetSlot = targetSlot,
        writeSlot = targetSlot,
        snapBlendFirst = if (isMidFade) (if (survivingSlot == 0) 0f else 1f) else null,
        targetBlend = if (targetSlot == 0) 0f else 1f
    )
}

internal class HeroBackdropSlotLoadState<T : Any> {
    private val lastLoaded = arrayOfNulls<Any?>(2)
    private val hasError = booleanArrayOf(false, false)

    fun onSlotAssigned(slot: Int) {
        lastLoaded[slot] = null
        hasError[slot] = false
    }

    fun onSlotSuccess(slot: Int, model: T) {
        lastLoaded[slot] = model
        hasError[slot] = false
    }

    fun onSlotError(slot: Int) {
        lastLoaded[slot] = null
        hasError[slot] = true
    }

    fun isLoaded(slot: Int, model: T): Boolean =
        !hasError[slot] && lastLoaded[slot] == model
}

internal class HeroBackdropSlotController<T : Any>(
    initialModel: T? = null
) {
    var slotAModel by mutableStateOf<T?>(initialModel)
        private set
    var slotBModel by mutableStateOf<T?>(null)
        private set
    var slotAGeneration by mutableIntStateOf(0)
        private set
    var slotBGeneration by mutableIntStateOf(0)
        private set
    var activeSlot: Int = 0
        private set
    var loadedImageModel by mutableStateOf<T?>(null)
        private set
    private val loadState = HeroBackdropSlotLoadState<T>()

    fun planTransition(newModel: T, blend: Float): HeroBackdropSlotPlan {
        val currentA = slotAModel
        val currentB = slotBModel
        return planHeroBackdropSlotTransition(
            activeSlot = activeSlot,
            blend = blend,
            slotAModel = currentA,
            slotBModel = currentB,
            newModel = newModel,
            slotALoaded = currentA != null && loadState.isLoaded(0, currentA),
            slotBLoaded = currentB != null && loadState.isLoaded(1, currentB)
        )
    }

    fun applyPlan(plan: HeroBackdropSlotPlan, newModel: T) {
        if (plan.writeSlot == 0) {
            loadState.onSlotAssigned(0)
            slotAModel = newModel
        } else if (plan.writeSlot == 1) {
            loadState.onSlotAssigned(1)
            slotBModel = newModel
        }
        activeSlot = plan.targetSlot
        loadedImageModel = if (loadState.isLoaded(activeSlot, newModel)) newModel else null
    }

    suspend fun applyTransition(
        newModel: T,
        currentBlend: () -> Float,
        snapBlend: suspend (Float) -> Unit,
        animateBlend: suspend (Float) -> Unit
    ): HeroBackdropSlotPlan {
        val plan = planTransition(newModel, currentBlend())
        if (plan.snapBlendFirst != null) {
            snapBlend(plan.snapBlendFirst)
        }
        applyPlan(plan, newModel)
        if (plan.isNoOp) return plan
        animateBlend(plan.targetBlend)
        return plan
    }

    fun onNewModel(newModel: T, blend: Float): HeroBackdropSlotPlan =
        planTransition(newModel, blend).also { applyPlan(it, newModel) }

    fun onSuccess(slot: Int, model: T) {
        val slotModel = if (slot == 0) slotAModel else slotBModel
        if (slotModel == model) {
            loadState.onSlotSuccess(slot, model)
            if (activeSlot == slot) {
                loadedImageModel = model
            }
        }
    }

    fun onError(slot: Int, model: T) {
        val slotModel = if (slot == 0) slotAModel else slotBModel
        if (slotModel == model) {
            loadState.onSlotError(slot)
            if (activeSlot == slot || loadedImageModel == model) {
                loadedImageModel = null
            }
            if (slot == 0) {
                slotAModel = null
                slotAGeneration++
            } else {
                slotBModel = null
                slotBGeneration++
            }
        }
    }
}

@Composable
internal fun ModernHeroScene(
    state: () -> ModernHeroSceneState,
    isFullScreen: () -> Boolean,
    bgColor: Color,
    modifier: Modifier,
    requestWidthPx: Int,
    requestHeightPx: Int
) {
    ModernHeroMediaLayer(
        heroBackdrop = { state().heroBackdrop },
        backdropIsCover = { state().heroBackdropIsCover },
        modifier = modifier,
        requestWidthPx = requestWidthPx,
        requestHeightPx = requestHeightPx
    )
    ModernHeroGradientLayer(
        bgColor = bgColor,
        isFullScreen = isFullScreen,
        modifier = modifier
    )
}

/** Strong enough to dissolve the lettering of a folder cover into color. */
private const val COVER_BACKDROP_BLUR_RADIUS = 90

@Composable
internal fun ModernHeroMediaLayer(
    heroBackdrop: () -> String?,
    backdropIsCover: () -> Boolean = { false },
    modifier: Modifier,
    requestWidthPx: Int,
    requestHeightPx: Int
) {
    val latestHeroBackdrop = rememberUpdatedState(heroBackdrop)
    val localContext = LocalContext.current

    // Backdrop URL is managed upstream (heroSceneStateLambda freezes it during rapid nav / scroll).
    val rawBackdrop by remember { derivedStateOf { latestHeroBackdrop.value() } }
    val latestBackdropIsCover = rememberUpdatedState(backdropIsCover)
    val rawIsCover by remember { derivedStateOf { latestBackdropIsCover.value() } }
    val displayedBackdropRef = remember { arrayOf(HeroBackdropState.lastDisplayedUrl ?: rawBackdrop) }
    val displayedIsCoverRef = remember { booleanArrayOf(false) }
    val displayedBackdrop = if (rawBackdrop != null) {
        displayedIsCoverRef[0] = rawIsCover
        rawBackdrop!!.also { displayedBackdropRef[0] = it }
    } else {
        displayedBackdropRef[0]
    }
    val displayedIsCover = displayedIsCoverRef[0]
    val imageModel = remember(
        localContext,
        displayedBackdrop,
        displayedIsCover,
        requestWidthPx,
        requestHeightPx
    ) {
        displayedBackdrop?.let { rawUrl ->
            ImageRequest.Builder(localContext)
                .data(rawUrl)
                .size(width = requestWidthPx, height = requestHeightPx)
                .apply {
                    if (displayedIsCover) {
                        transformations(com.nuvio.tv.ui.util.BlurTransformation(radius = COVER_BACKDROP_BLUR_RADIUS))
                    }
                }
                .build()
        }
    }
    // Persistent 2-slot A/B ping-pong layers keep AsyncImagePainter alive across focus moves
    // and crossfade strictly inside graphicsLayer draw phase (0 painter teardowns, 0 black flashes).
    val slotController = remember { HeroBackdropSlotController<ImageRequest>(initialModel = imageModel) }
    val backdropBlend = remember { Animatable(0f) }
    LaunchedEffect(imageModel) {
        if (imageModel == null) return@LaunchedEffect
        slotController.applyTransition(
            newModel = imageModel,
            currentBlend = { backdropBlend.value },
            snapBlend = { target -> backdropBlend.snapTo(target) },
            animateBlend = { target ->
                backdropBlend.animateTo(
                    targetValue = target,
                    animationSpec = tween(durationMillis = NuvioMotion.tokens.durations.overlay)
                )
            }
        )
    }
    // Keep HeroBackdropState in sync for navigation transitions.
    LaunchedEffect(displayedBackdrop) {
        if (!displayedIsCover) displayedBackdrop?.let { HeroBackdropState.update(it) }
    }

    Box(modifier = modifier) {
        val currentSlotAModel = slotController.slotAModel
        if (currentSlotAModel != null) {
            key(slotController.slotAGeneration) {
                AsyncImage(
                    model = currentSlotAModel,
                    contentDescription = null,
                    onSuccess = { slotController.onSuccess(0, currentSlotAModel) },
                    onError = { slotController.onError(0, currentSlotAModel) },
                    modifier = Modifier
                        .fillMaxSize()
                        .graphicsLayer {
                            compositingStrategy = CompositingStrategy.ModulateAlpha
                            alpha = 1f - backdropBlend.value
                        },
                    contentScale = ContentScale.Crop,
                    alignment = Alignment.TopEnd
                )
            }
        }
        val currentSlotBModel = slotController.slotBModel
        if (currentSlotBModel != null) {
            key(slotController.slotBGeneration) {
                AsyncImage(
                    model = currentSlotBModel,
                    contentDescription = null,
                    onSuccess = { slotController.onSuccess(1, currentSlotBModel) },
                    onError = { slotController.onError(1, currentSlotBModel) },
                    modifier = Modifier
                        .fillMaxSize()
                        .graphicsLayer {
                            compositingStrategy = CompositingStrategy.ModulateAlpha
                            alpha = backdropBlend.value
                        },
                    contentScale = ContentScale.Crop,
                    alignment = Alignment.TopEnd
                )
            }
        }
    }
}

@Composable
internal fun ModernHeroGradientLayer(
    bgColor: Color,
    isFullScreen: () -> Boolean,
    modifier: Modifier
) {
    val isRtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    Box(
        modifier = modifier
            .graphicsLayer {
                compositingStrategy = CompositingStrategy.Offscreen
            }
            .drawWithCache {
                val fullScreen = isFullScreen()
                val horizontalFadeEndX = size.width * if (fullScreen) 0.65f else 0.45f
                val colorStops = if (fullScreen) {
                    arrayOf(
                        0.0f to bgColor,
                        0.22f to bgColor.copy(alpha = 0.90f),
                        0.46f to bgColor.copy(alpha = 0.80f),
                        0.76f to bgColor.copy(alpha = 0.42f),
                        1.0f to Color.Transparent
                    )
                } else {
                    arrayOf(
                        0.0f to bgColor,
                        0.22f to bgColor.copy(alpha = 0.86f),
                        0.46f to bgColor.copy(alpha = 0.56f),
                        0.76f to bgColor.copy(alpha = 0.16f),
                        1.0f to Color.Transparent
                    )
                }
                val horizontalGradient = if (isRtl) {
                    Brush.horizontalGradient(
                        colorStops = colorStops,
                        startX = size.width,
                        endX = size.width - horizontalFadeEndX
                    )
                } else {
                    Brush.horizontalGradient(
                        colorStops = colorStops,
                        startX = 0f,
                        endX = horizontalFadeEndX
                    )
                }

                val bottomStripStartY = size.height * if (fullScreen) 0.64f else 0.82f
                val verticalGradient = Brush.verticalGradient(
                    colorStops = if (fullScreen) {
                        arrayOf(
                            0.0f to Color.Transparent,
                            0.30f to bgColor.copy(alpha = 0.35f),
                            0.60f to bgColor.copy(alpha = 0.75f),
                            1.0f to bgColor
                        )
                    } else {
                        arrayOf(
                            0.0f to Color.Transparent,
                            0.40f to bgColor.copy(alpha = 0.25f),
                            0.75f to bgColor.copy(alpha = 0.65f),
                            1.0f to bgColor
                        )
                    },
                    startY = bottomStripStartY,
                    endY = size.height
                )

                onDrawBehind {
                    // 1. Horizontal fade (reversed in RTL)
                    val rectLeft = if (isRtl) size.width - horizontalFadeEndX else 0f
                    drawRect(
                        brush = horizontalGradient,
                        topLeft = Offset(rectLeft, 0f),
                        size = Size(horizontalFadeEndX, size.height)
                    )
                    
                    // 2. Bottom vertical strip
                    drawRect(
                        brush = verticalGradient,
                        topLeft = Offset(0f, bottomStripStartY),
                        size = Size(size.width, size.height - bottomStripStartY)
                    )
                }
            }
    )
}

@Composable
internal fun HeroTitleBlock(
    previewProvider: () -> HeroPreview?,
    portraitMode: Boolean,
    descriptionAutoScrollEnabled: Boolean = false,
    modifier: Modifier = Modifier
) {
    // The provider reads hero state that is rewritten on every focus move, often with an equal
    // value. Deriving it recomposes this block only when what it shows actually changes.
    val latestPreviewProvider = rememberUpdatedState(previewProvider)
    val currentPreview by remember {
        derivedStateOf { latestPreviewProvider.value() }
    }

    var stablePreview by remember { mutableStateOf<HeroPreview?>(null) }

    LaunchedEffect(Unit) {
        snapshotFlow { latestPreviewProvider.value() }.collect { p ->
            if (p != null && stablePreview != p) stablePreview = p
        }
    }

    val displayPreview = currentPreview ?: stablePreview
    if (displayPreview == null) return

    Box(
        modifier = modifier,
        contentAlignment = Alignment.BottomStart
    ) {
        HeroTitleContent(
            previewProvider = { displayPreview },
            portraitMode = portraitMode,
            descriptionAutoScrollEnabled = descriptionAutoScrollEnabled
        )
    }
}

private const val HERO_GENRE_COUNT = 2

/** What a title won, not what it is about, so it must not take a genre's place. */
private const val AWARD_GENRE = "Award Winning"

@Composable
private fun HeroTitleContent(
    previewProvider: () -> HeroPreview?,
    portraitMode: Boolean,
    descriptionAutoScrollEnabled: Boolean = false
) {
    val preview = previewProvider() ?: return
    val highlighterEnabled = LocalRecompositionHighlighterEnabled.current
    val descriptionMaxLines = 4
    val descriptionScale = if (portraitMode) 0.90f else 1f
    val titleScale = if (portraitMode) 0.92f else 1f
    val metaScale = 1f
    val titleSpacing = NuvioTheme.spacing.sm * titleScale
    val metaSpacing = NuvioTheme.spacing.sm * metaScale
    val context = LocalContext.current
    val density = LocalDensity.current
    val displayCompact = MaterialTheme.typography.displayMedium
    val labelMedium = MaterialTheme.typography.labelMedium
    val bodyMedium = MaterialTheme.typography.bodyMedium
    val logoMaxWidthPx = remember(density) { with(density) { 220.dp.roundToPx() } }
    val logoHeightPx = remember(density) { with(density) { 100.dp.roundToPx() } }

    val logoModel = remember(context, preview.logo, logoMaxWidthPx, logoHeightPx) {
        preview.logo?.let {
            ImageRequest.Builder(context)
                .data(it)
                .crossfade(true)
                .size(width = logoMaxWidthPx, height = logoHeightPx)
                .build()
        }
    }
    val scaledTitleStyle = remember(displayCompact, titleScale) {
        displayCompact.copy(
            fontSize = displayCompact.fontSize * titleScale,
            lineHeight = displayCompact.lineHeight * titleScale
        )
    }
    val scaledDescriptionStyle = remember(bodyMedium, descriptionScale) {
        bodyMedium.copy(
            fontSize = bodyMedium.fontSize * descriptionScale,
            lineHeight = bodyMedium.lineHeight * descriptionScale
        )
    }

    Column(
        modifier = if (highlighterEnabled) Modifier.recompositionHighlighter() else Modifier,
        verticalArrangement = Arrangement.spacedBy(titleSpacing)
    ) {
        var logoLoadFailed by remember(preview.logo) { mutableStateOf(false) }
        val showLogo = !preview.logo.isNullOrBlank() && !logoLoadFailed
        if (showLogo) {
            AsyncImage(
                model = logoModel,
                contentDescription = preview.title,
                onError = { logoLoadFailed = true },
                modifier = Modifier
                    .height(100.dp)
                    .widthIn(min = 100.dp, max = 220.dp)
                    .fillMaxWidth(),
                contentScale = ContentScale.Fit,
                alignment = Alignment.CenterStart
            )
        } else if (preview.title.isNotBlank()) {
            NuvioFastText(
                text = preview.title,
                style = scaledTitleStyle,
                color = NuvioTheme.colors.TextPrimary,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
        }

        val localizedStatus = rememberHeroStatusBadgeText(preview.statusText, preview.isSeries)
        val secondaryMeta = remember(
            preview.secondaryHighlightText,
            preview.ageRatingText,
            localizedStatus,
            preview.languageText
        ) {
            ModernHeroSecondaryMeta(
                highlightText = preview.secondaryHighlightText?.trim()?.takeIf { it.isNotBlank() },
                ageRating = heroAgeRatingBadgeText(preview.ageRatingText),
                status = localizedStatus,
                details = buildList {
                    preview.languageText?.trim()?.takeIf { it.isNotBlank() }?.let(::add)
                }
            )
        }

        val secondaryHighlightText = secondaryMeta.highlightText
        val ageRatingBadge = secondaryMeta.ageRating
        val statusBadge = secondaryMeta.status
        val secondaryDetails = secondaryMeta.details
        val hasSecondaryBadge = ageRatingBadge != null || statusBadge != null

        preview.episodeTitle?.takeIf { it.isNotBlank() }?.let { episodeTitle ->
            NuvioFastText(
                text = episodeTitle,
                style = MaterialTheme.typography.titleMedium,
                color = NuvioTheme.colors.TextPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(metaSpacing)
        ) {
            val episodeOfTotal = preview.episodeOfTotal()?.let { (episode, total) ->
                stringResource(R.string.episode_number_of_total, episode, total)
            }
            val leadingMeta = remember(episodeOfTotal, preview.contentTypeText, preview.genres, context) {
                buildList {
                    (episodeOfTotal ?: preview.contentTypeText)?.takeIf { it.isNotBlank() }?.let(::add)
                    preview.genres
                        .filter { it.isNotBlank() && !it.equals(AWARD_GENRE, ignoreCase = true) }
                        .take(HERO_GENRE_COUNT)
                        .forEach { genre -> add(com.nuvio.tv.ui.util.localizedGenreLabel(context, genre)) }
                }
            }
            val hasLeadingMeta = leadingMeta.isNotEmpty()

            val runtimeText = preview.runtimeText
            val yearText = preview.yearText
            val scoreText = preview.malScore?.let { score ->
                formatMalScoreBadge(stringResource(R.string.detail_score_label_mal), score)
            }
            val hasTrailingMeta = !runtimeText.isNullOrBlank() || !yearText.isNullOrBlank() || scoreText != null

            leadingMeta.forEachIndexed { index, text ->
                if (index > 0) HeroMetaDivider(metaScale)
                NuvioFastText(
                    text = text,
                    style = labelMedium,
                    color = NuvioTheme.colors.TextSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    // Only the last one gives way, so the year and the score always fit.
                    modifier = if (hasTrailingMeta && index == leadingMeta.lastIndex) {
                        Modifier.weight(1f, fill = false)
                    } else {
                        Modifier
                    }
                )
            }

            if (hasTrailingMeta) {
                if (hasLeadingMeta) {
                    HeroMetaDivider(metaScale)
                }
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(metaSpacing)
                ) {
                    if (!runtimeText.isNullOrBlank()) {
                        NuvioFastText(
                            text = runtimeText,
                            style = labelMedium,
                            color = NuvioTheme.colors.TextSecondary,
                            maxLines = 1
                        )
                    }
                    if (!runtimeText.isNullOrBlank() && !yearText.isNullOrBlank()) {
                        HeroMetaDivider(metaScale)
                    }
                    if (!yearText.isNullOrBlank()) {
                        NuvioFastText(
                            text = yearText,
                            style = labelMedium,
                            color = NuvioTheme.colors.TextSecondary,
                            maxLines = 1
                        )
                    }
                    // Last on the line: it arrives after the rest, so nothing beside it moves.
                    if (scoreText != null) {
                        if (!runtimeText.isNullOrBlank() || !yearText.isNullOrBlank()) {
                            HeroMetaDivider(metaScale)
                        }
                        NuvioFastText(
                            text = scoreText,
                            style = labelMedium,
                            color = NuvioTheme.colors.TextPrimary,
                            maxLines = 1
                        )
                    }
                }
            }
        }

        if (secondaryHighlightText != null || ageRatingBadge != null || statusBadge != null || secondaryDetails.isNotEmpty()) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(metaSpacing)
            ) {
                val semiBoldLabelMedium = remember(labelMedium) { labelMedium.copy(fontWeight = FontWeight.SemiBold) }
        secondaryHighlightText?.let { text ->
                    NuvioFastText(
                        text = text,
                        style = semiBoldLabelMedium,
                        color = NuvioTheme.colors.TextPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                if (secondaryHighlightText != null && (hasSecondaryBadge || secondaryDetails.isNotEmpty())) {
                    HeroMetaDivider(
                        scale = metaScale,
                        visible = hasSecondaryBadge || secondaryDetails.isNotEmpty()
                    )
                }
                HeroAgeRatingStatusBadges(
                    ageRatingBadge = ageRatingBadge,
                    statusBadge = statusBadge,
                    textStyle = labelMedium,
                    contentColor = NuvioTheme.colors.TextPrimary
                )
                if ((ageRatingBadge != null || statusBadge != null) && secondaryDetails.isNotEmpty()) {
                    HeroMetaDivider(
                        scale = metaScale,
                        visible = secondaryDetails.isNotEmpty()
                    )
                }
                secondaryDetails.forEachIndexed { index, value ->
                    NuvioFastText(
                        text = value,
                        style = labelMedium,
                        color = NuvioTheme.colors.TextTertiary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    if (index < secondaryDetails.lastIndex) {
                        HeroMetaDivider(metaScale)
                    }
                }
            }
        }

        preview.description?.takeIf { it.isNotBlank() }?.let { description ->
            val descriptionStyle = remember(description, scaledDescriptionStyle) {
                scaledDescriptionStyle.copy(textDirection = description.contentTextDirection())
            }
            AutoScrollingText(
                text = description,
                style = descriptionStyle,
                color = NuvioTheme.colors.TextPrimary,
                maxLines = descriptionMaxLines,
                autoScrollEnabled = descriptionAutoScrollEnabled,
            )
        }
    }
}

@Composable
private fun HeroMetaDivider(
    scale: Float,
    visible: Boolean = true
) {
    Box(
        modifier = Modifier
            .size((NuvioTheme.spacing.xs * scale).coerceAtLeast(NuvioTheme.spacing.xxs))
            .clip(RoundedCornerShape(percent = 50))
            .graphicsLayer { alpha = if (visible) 1f else 0f }
            .background(NuvioTheme.colors.TextTertiary.copy(alpha = 0.78f))
    )
}


