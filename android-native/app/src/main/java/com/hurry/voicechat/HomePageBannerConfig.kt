package com.hurry.voicechat

/**
 * Static repository-owned homepage campaign banners.
 * Each campaign is kept as one entry with its own background and foreground artwork.
 */
internal object HomePageBannerConfig {
    private const val PUBLIC = "https://raw.githubusercontent.com/khaiwilsan676-alt/Khai-dev/main/public/"

    val banners = listOf(
        // Family entry banner: opens the existing Family page.
        HomeBanner(
            imageUrl = PUBLIC + "file_00000000733082108b77cff496257481.png",
            link = ""
        ),
        HomeBanner(
            imageUrl = "",
            link = "",
            backgroundUrl = PUBLIC + "file_000000002a20824393cd535aab661417.png",
            foregroundUrl = PUBLIC + "file_00000000bb8081f6bca8641370b67106.png"
        ),
        HomeBanner(
            imageUrl = "",
            link = "",
            backgroundUrl = PUBLIC + "file_00000000497081f68f7c30b0cc950eed.png",
            foregroundUrl = PUBLIC + "file_00000000562881f4926a796225a68ada.png"
        )
    )
}
