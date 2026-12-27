package com.kgwlabs.ogar.drawer

import android.content.pm.ApplicationInfo
import androidx.annotation.StringRes
import com.kgwlabs.ogar.R

/**
 * Folders Ogar can suggest without sending anything outside the phone.
 *
 * [words] are whole words from the app name or package name, and a trailing `*` matches a prefix.
 * [packages] are package names or their beginnings. [folderNames] help to recognize a folder the
 * user already has. All of it is general knowledge about popular apps, in English and Polish.
 */
enum class AppCategory(
    @StringRes val title: Int,
    folderNames: String,
    words: String,
    val packages: List<String> = emptyList(),
) {
    GAMES(
        R.string.category_games, "games gry",
        "game games gra gry puzzle chess szachy sudoku solitaire pasjans",
        listOf("com.king.", "com.supercell.", "com.rovio.", "com.mojang.", "com.roblox."),
    ),
    PARCELS(
        R.string.category_parcels, "parcels paczki przesylki",
        "inpost dhl dpd gls fedex ups furgonetka paczk* przesylk* parcel* courier* kurier* poczta",
    ),
    FINANCE(
        R.string.category_finance, "finance finanse banki bank pieniadze money",
        "bank* mbank ipko iko revolut paypal wallet portfel wise blik finan* budget budzet kantor crypto krypto* " +
            "binance coinbase invest* ubezpiecz* insurance platnosci pay",
    ),
    SHOPPING(
        R.string.category_shopping, "shopping zakupy sklepy",
        "shop shopping sklep* zakup* store market allegro amazon ebay olx vinted temu shein aliexpress zalando " +
            "ikea lidl biedronka rossmann zabka kaufland auchan decathlon castorama empik ceneo pepper",
        listOf("com.einnovation.temu"),
    ),
    FOOD(
        R.string.category_food, "food jedzenie restauracje",
        "food pizza restaur* przepis* recipe* glovo wolt pyszne ubereats mcdonalds mcdonald kfc starbucks " +
            "kuchni* cook* jedzeni*",
        listOf("com.ubercab.eats"),
    ),
    TRAVEL(
        R.string.category_travel, "travel podroze transport dojazdy maps mapy",
        "maps mapy mapa map waze navi* nawigacj* uber bolt freenow taxi parking autopay jakdojade koleo pkp " +
            "intercity bilet* ticket* flight* lot ryanair wizz* booking airbnb hotel* trip* travel* podroz* " +
            "metro train* pociag* bus autobus* flixbus yanosik",
    ),
    COMMUNICATION(
        R.string.category_communication, "communication komunikacja komunikatory messages wiadomosci social spolecznosci",
        "whatsapp messenger telegram signal viber skype discord slack facebook instagram threads twitter snapchat " +
            "tiktok linkedin reddit pinterest wechat teams zoom messages wiadomosci sms mail gmail outlook poczta " +
            "phone telefon contacts kontakty dialer meet chat* bluesky mastodon",
        listOf("com.zhiliaoapp.musically", "com.twitter.android", "com.google.android.gm"),
    ),
    MEDIA(
        R.string.category_media, "media music muzyka video wideo film filmy entertainment rozrywka",
        "spotify youtube netflix hbo max disney tidal deezer soundcloud music muzyk* radio podcast* video wideo " +
            "player odtwarzacz vlc plex kodi film* movie* kino cinema tv vod audiobook* audioteka storytel twitch",
    ),
    BOOKS_AND_NEWS(
        R.string.category_books_news, "news wiadomosci reading czytanie ksiazki books prasa",
        "news newsy kindle legimi ebook* book books ksiazk* reader czytnik gazeta wyborcza onet interia feedly " +
            "pocket medium magazine",
    ),
    PHOTOS(
        R.string.category_photos, "photos zdjecia foto photography fotografia",
        "camera aparat gallery galeria photo* foto* zdjeci* lightroom snapseed canva picsart gopro insta360",
    ),
    HEALTH(
        R.string.category_health, "health zdrowie sport fitness",
        "health zdrow* fit fitness fitbit garmin strava workout* trening* run* bieg* gym silownia yoga joga sleep " +
            "sen diet* calori* kalor* pacjent* patient* lekarz* doctor* medic* medyc* apteka pharmacy medicover " +
            "luxmed znanylekarz pulse",
    ),
    WORK(
        R.string.category_work, "work praca office biuro productivity produktywnosc dokumenty",
        "calendar kalendarz docs dokumenty sheets arkusze slides prezentacje drive dysk word excel powerpoint " +
            "onedrive dropbox notion trello asana jira evernote onenote notes notatki keep tasks zadania todo todoist " +
            "pdf acrobat scanner skaner office github gitlab",
    ),
    HOME(
        R.string.category_home, "home dom smart",
        "smartthings homeassistant tuya hue philips roborock xiaomi mihome alexa sonos ewelink shelly tapo " +
            "kasa ring netatmo tado dyson irobot eufy",
        listOf("com.google.android.apps.chromecast.app", "com.xiaomi.smarthome", "io.homeassistant."),
    ),
    EDUCATION(
        R.string.category_education, "education edukacja nauka learning jezyki",
        "duolingo babbel memrise anki quizlet learn* nauka edukacj* education school szkola librus vulcan " +
            "dictionary slownik* course* kurs* coursera udemy photomath",
    ),
    AI(
        R.string.category_ai, "ai asystenci assistants",
        "ai claude chatgpt openai gemini copilot perplexity grok mistral deepseek",
        listOf("com.anthropic.claude", "com.openai.chatgpt"),
    ),
    OFFICIAL(
        R.string.category_official, "official urzedowe urzad administracja government",
        "mobywatel ikp epuap mojeikp zus gov podatk*",
        listOf("pl.nask.mobywatel", "pl.gov."),
    ),
    TOOLS(
        R.string.category_tools, "tools narzedzia system",
        "settings ustawienia calculator kalkulator clock zegar files pliki file manager menedzer flashlight latarka " +
            "compass kompas recorder dyktafon weather pogoda vpn authenticator password* hasl* 1password bitwarden " +
            "translate tlumacz browser przegladarka chrome firefox opera edge brave speedtest wifi analyzer remote " +
            "anydesk teamviewer cleaner backup measure miarka tools narzedzia play",
    ),
    ;

    val folderNames: Set<String> = folderNames.split(' ').toSet()
    private val exactWords: Set<String>
    private val prefixes: List<String>

    init {
        val (starred, exact) = words.split(' ').partition { it.endsWith('*') }
        exactWords = exact.toSet()
        prefixes = starred.map { it.removeSuffix("*") }
    }

    fun matchesWord(word: String): Boolean = word in exactWords || prefixes.any(word::startsWith)
}

/** Words that appear in most package names and say nothing about the app. */
private val packageNoise = setOf(
    "com", "org", "net", "pl", "eu", "io", "app", "apps", "android", "mobile", "google", "samsung", "oneplus",
    "oplus", "coloros", "main", "client", "de", "uk", "co", "microsoft",
)

/**
 * The best category for an app, or null when guessing would be random. The app name counts more than
 * the package name, and the category declared by the author is a fallback, as it is often too broad.
 */
fun categorize(app: AppEntry): AppCategory? {
    if (app.systemCategory == ApplicationInfo.CATEGORY_GAME) return AppCategory.GAMES
    AppCategory.entries.find { category -> category.packages.any(app.packageName::startsWith) }?.let { return it }

    val labelWords = app.normalizedLabel.split(' ')
    AppCategory.entries.find { category -> labelWords.any(category::matchesWord) }?.let { return it }
    val packageWords = app.packageWords - packageNoise
    AppCategory.entries.find { category -> packageWords.any(category::matchesWord) }?.let { return it }

    return when (app.systemCategory) {
        ApplicationInfo.CATEGORY_AUDIO, ApplicationInfo.CATEGORY_VIDEO -> AppCategory.MEDIA
        ApplicationInfo.CATEGORY_IMAGE -> AppCategory.PHOTOS
        ApplicationInfo.CATEGORY_SOCIAL -> AppCategory.COMMUNICATION
        ApplicationInfo.CATEGORY_NEWS -> AppCategory.BOOKS_AND_NEWS
        ApplicationInfo.CATEGORY_MAPS -> AppCategory.TRAVEL
        ApplicationInfo.CATEGORY_PRODUCTIVITY -> AppCategory.WORK
        ApplicationInfo.CATEGORY_ACCESSIBILITY -> AppCategory.TOOLS
        else -> null
    }
}
