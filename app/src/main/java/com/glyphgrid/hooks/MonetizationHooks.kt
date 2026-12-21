package com.glyphgrid.hooks

import com.glyphgrid.data.PlayerPrefsRepository

/**
 * Clean, decoupled monetization & analytics interfaces.
 * Zero hardcoded ad keys, zero blocking when offline, and strict cooldowns
 * so ads NEVER appear mid-puzzle or during onboarding World 1.
 */
interface RewardedHintProvider {
    fun isRewardAvailable(): Boolean
    fun showRewardedHint(onRewardEarned: (sparksGranted: Int) -> Unit, onUnavailable: () -> Unit)
}

interface InterstitialAdGate {
    fun maybeShowMilestoneInterstitial(
        completedLevelId: Int,
        isWorldCompletion: Boolean,
        onContinue: () -> Unit
    )
}

interface BannerAdSlot {
    fun shouldShowBanner(adsRemoved: Boolean): Boolean
}

interface RemoveAdsEntitlement {
    fun isAdsRemoved(): Boolean
    fun restoreOrPurchase(onStateChanged: (Boolean) -> Unit)
}

/**
 * Offline-safe default implementations ready to swap with AdMob / Play Billing SDKs at launch.
 */
class DefaultMonetizationHooks(
    private val prefs: PlayerPrefsRepository
) : RewardedHintProvider, InterstitialAdGate, BannerAdSlot, RemoveAdsEntitlement {

    override fun isRewardAvailable(): Boolean = true // Offline preview active; swap with live AdMob SDK when configured

    override fun showRewardedHint(onRewardEarned: (Int) -> Unit, onUnavailable: () -> Unit) {
        if (isRewardAvailable()) {
            onRewardEarned(5)
        } else {
            onUnavailable()
        }
    }

    override fun maybeShowMilestoneInterstitial(
        completedLevelId: Int,
        isWorldCompletion: Boolean,
        onContinue: () -> Unit
    ) {
        if (prefs.adsRemoved || completedLevelId <= 50) {
            onContinue()
            return
        }
        val now = System.currentTimeMillis()
        val cooldownMs = 180_000L // Minimum 3-minute cooldown, milestone-only
        if (isWorldCompletion && now - prefs.lastInterstitialShownMs >= cooldownMs) {
            prefs.lastInterstitialShownMs = now
            // Live interstitial SDK hook would display here before calling onContinue()
        }
        onContinue()
    }

    override fun shouldShowBanner(adsRemoved: Boolean): Boolean = !adsRemoved

    override fun isAdsRemoved(): Boolean = prefs.adsRemoved

    override fun restoreOrPurchase(onStateChanged: (Boolean) -> Unit) {
        onStateChanged(prefs.adsRemoved)
    }
}
