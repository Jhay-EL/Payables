package com.app.payables.theme

import androidx.compose.animation.AnimatedContentTransitionScope
import androidx.compose.animation.ContentTransform
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.core.spring
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.ui.Alignment
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize

/**
 * Centralized animated page and panel transitions calibrated to Material 3 Expressive
 * spatial and effects spring physics (`ExpressiveMotionTokens`).
 */
object AppTransitions {

    // M3 1.5.0 ExpressiveMotionTokens spatial & effects spring parameters
    const val EXPRESSIVE_DEFAULT_SPATIAL_DAMPING = 0.8f
    const val EXPRESSIVE_DEFAULT_SPATIAL_STIFFNESS = 380f
    const val EXPRESSIVE_FAST_SPATIAL_DAMPING = 0.6f
    const val EXPRESSIVE_FAST_SPATIAL_STIFFNESS = 800f
    const val EXPRESSIVE_SLOW_SPATIAL_DAMPING = 0.8f
    const val EXPRESSIVE_SLOW_SPATIAL_STIFFNESS = 200f
    const val EXPRESSIVE_DEFAULT_EFFECTS_DAMPING = 1.0f
    const val EXPRESSIVE_DEFAULT_EFFECTS_STIFFNESS = 1600f
    const val EXPRESSIVE_FAST_EFFECTS_STIFFNESS = 3800f

    private fun spatialSlideSpec() = spring<IntOffset>(
        dampingRatio = EXPRESSIVE_DEFAULT_SPATIAL_DAMPING,
        stiffness = EXPRESSIVE_DEFAULT_SPATIAL_STIFFNESS,
    )

    private fun subScreenSpatialSlideSpec() = spring<IntOffset>(
        dampingRatio = EXPRESSIVE_DEFAULT_SPATIAL_DAMPING,
        stiffness = 460f,
    )

    private fun effectsFadeSpec() = spring<Float>(
        dampingRatio = EXPRESSIVE_DEFAULT_EFFECTS_DAMPING,
        stiffness = EXPRESSIVE_DEFAULT_EFFECTS_STIFFNESS,
    )

    /**
     * Expressive spring-driven Shared Axis (X) transition for top-level routes.
     */
    fun <S> materialSharedAxisHorizontal(
        isForward: (initial: S, target: S) -> Boolean,
        distanceFraction: Float = 0.25f,
        clip: Boolean = true,
    ): AnimatedContentTransitionScope<S>.() -> ContentTransform = {
        val forward = isForward(initialState, targetState)
        if (forward) {
            (slideInHorizontally(animationSpec = spatialSlideSpec()) { (it * distanceFraction).toInt() } +
                fadeIn(animationSpec = effectsFadeSpec())) togetherWith
                (slideOutHorizontally(animationSpec = spatialSlideSpec()) { -(it * distanceFraction).toInt() } +
                    fadeOut(animationSpec = effectsFadeSpec()))
        } else {
            (slideInHorizontally(animationSpec = spatialSlideSpec()) { -(it * distanceFraction).toInt() } +
                fadeIn(animationSpec = effectsFadeSpec())) togetherWith
                (slideOutHorizontally(animationSpec = spatialSlideSpec()) { (it * distanceFraction).toInt() } +
                    fadeOut(animationSpec = effectsFadeSpec()))
        }.using(SizeTransform(clip = clip))
    }

    /** Expressive shared-axis transition tuned for in-screen sub-views (e.g., AddPayable subflows). */
    fun <S> subScreenSharedAxisHorizontal(
        isForward: (initial: S, target: S) -> Boolean,
        clip: Boolean = true,
    ): AnimatedContentTransitionScope<S>.() -> ContentTransform = {
        val forward = isForward(initialState, targetState)
        val fraction = 0.22f
        if (forward) {
            (slideInHorizontally(animationSpec = subScreenSpatialSlideSpec()) { (it * fraction).toInt() } +
                fadeIn(animationSpec = effectsFadeSpec())) togetherWith
                (slideOutHorizontally(animationSpec = subScreenSpatialSlideSpec()) { -(it * fraction).toInt() } +
                    fadeOut(animationSpec = effectsFadeSpec()))
        } else {
            (slideInHorizontally(animationSpec = subScreenSpatialSlideSpec()) { -(it * fraction).toInt() } +
                fadeIn(animationSpec = effectsFadeSpec())) togetherWith
                (slideOutHorizontally(animationSpec = subScreenSpatialSlideSpec()) { (it * fraction).toInt() } +
                    fadeOut(animationSpec = effectsFadeSpec()))
        }.using(SizeTransform(clip = clip))
    }

    /** Expressive vertical expand + fade enter transition for inline search/filter panels. */
    fun inlinePanelExpandEnter(): EnterTransition =
        expandVertically(
            animationSpec = spring<IntSize>(
                dampingRatio = EXPRESSIVE_DEFAULT_SPATIAL_DAMPING,
                stiffness = EXPRESSIVE_DEFAULT_SPATIAL_STIFFNESS,
            ),
            expandFrom = Alignment.Top,
        ) + fadeIn(animationSpec = effectsFadeSpec())

    /** Expressive vertical shrink + fade exit transition for inline search/filter panels. */
    fun inlinePanelShrinkExit(): ExitTransition =
        shrinkVertically(
            animationSpec = spring<IntSize>(
                dampingRatio = EXPRESSIVE_DEFAULT_EFFECTS_DAMPING,
                stiffness = 600f,
            ),
            shrinkTowards = Alignment.Top,
        ) + fadeOut(
            animationSpec = spring(
                dampingRatio = EXPRESSIVE_DEFAULT_EFFECTS_DAMPING,
                stiffness = EXPRESSIVE_FAST_EFFECTS_STIFFNESS,
            ),
        )

    /** Expressive cross-fade transition for inline content swaps (e.g., header vs search input). */
    fun contentFade(clipSize: Boolean = true): ContentTransform =
        ContentTransform(
            targetContentEnter = fadeIn(animationSpec = effectsFadeSpec()),
            initialContentExit = fadeOut(animationSpec = effectsFadeSpec()),
            sizeTransform = SizeTransform(clip = clipSize),
        )
}
