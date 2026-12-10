package io.nekohasekai.sagernet.tugyi

/**
 * Tugyi Pro region model - the SINGLE list of regions (Hsu, 2026-11-05).
 *
 * Regions are NOT hardcoded in the layout: the home UI (country pill
 * list, map dots) is built from TugyiCountry.all(). To add a region
 * later, add ONE entry here (plus its engine output file) - no layout
 * or UI code changes are needed.
 *
 * Home shows ONLY these regions. No node list, no IPs on home.
 * Live files are published by the GitHub engine in the Tugyi-Pro repo
 * (output/th.txt, output/sg.txt, output/jp.txt, output/us.txt),
 * already ranked by median HTTP-over-proxy latency with dead nodes
 * removed. TH replaces HK 2026-11-27 (Hsu: "Hk ကို လုံးဂ ဖြုတ်လိုက်မယ်",
 * "Thai ကို အစားထိုး" - the four countries are TH/SG/US/JP).
 * The phone only downloads these small files; it does not
 * bulk-test hundreds of nodes itself.
 */
enum class TugyiCountry(
    val code: String,
    val displayName: String,
    val liveFile: String,
    /** Full name shown in the country pill, e.g. "Singapore". */
    val fullName: String,
    /** Flag shown in the country pill. */
    val flag: String,
    /** Map position of this region (for the route map dot). */
    val lon: Double,
    val lat: Double,
) {
    SG("SG", "SG", "sg.txt", "Singapore", "🇸🇬", 103.85, 1.29),
    JP("JP", "JP", "jp.txt", "Japan", "🇯🇵", 139.75, 35.68),
    TH("TH", "TH", "th.txt", "Thailand", "🇹🇭", 100.5, 13.75),
    US("US", "US", "us.txt", "United States", "🇺🇸", -98.0, 39.0);

    companion object {
        const val GITHUB_RAW_BASE =
            "https://raw.githubusercontent.com/luluthuthulay/Tugyi-Pro/main/output/"

        fun liveUrl(country: TugyiCountry): String =
            GITHUB_RAW_BASE + country.liveFile

        /** Mirror of the same live files on the jsDelivr CDN.
         * Phone evidence 2026-12-10: the carrier reset direct
         * connections to raw.githubusercontent.com ("connection
         * reset by peer"), so the list refresh failed while the
         * tunnel itself worked. The mirror serves the identical
         * repo files from a different host; it is only a fallback
         * (the raw URL stays primary - it is fresher). */
        const val MIRROR_BASE =
            "https://cdn.jsdelivr.net/gh/luluthuthulay/Tugyi-Pro@main/output/"

        fun mirrorUrl(country: TugyiCountry): String =
            MIRROR_BASE + country.liveFile

        /** The whole region list, in display order. */
        fun all(): List<TugyiCountry> = entries
    }
}
