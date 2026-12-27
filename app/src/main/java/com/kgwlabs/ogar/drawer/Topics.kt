package com.kgwlabs.ogar.drawer

import android.content.pm.ApplicationInfo
import androidx.annotation.StringRes
import com.kgwlabs.ogar.R

/**
 * Subjects of folders that Ogar can suggest without sending anything outside the phone.
 *
 * [clues] are separated by commas. A clue with a dot is a package name or its beginning, a clue
 * with a space is a phrase from the app name, and any other one is a whole word from the app name
 * or package name. A trailing `*` matches the beginning of a word. All of it is general knowledge
 * about popular apps, in English and Polish. Words with many meanings are left out on purpose:
 * an app outside folders is better than an app in a wrong one.
 *
 * [folderNames] recognize a folder the user already has. A topic with too few apps for its own
 * folder joins its [broader] topic.
 */
enum class AppTopic(
    @StringRes val title: Int,
    folderNames: String,
    clues: String,
    val broader: AppTopic? = null,
    /** Categories declared by authors that agree with this topic. They never decide alone. */
    val hints: Set<Int> = emptySet(),
) {
    GAMES(
        R.string.topic_games, "game*, gry, gier",
        """
        game, games, gra, gry, puzzle, chess, szachy, sudoku, solitaire, pasjans, steam, xbox, playstation, nintendo,
        lichess, geforce now, com.king, com.supercell, com.rovio, com.mojang, com.roblox, com.valvesoftware,
        com.epicgames, com.google.android.play.games, com.scee
        """,
        hints = setOf(ApplicationInfo.CATEGORY_GAME),
    ),
    AI(
        R.string.topic_ai, "ai, asystenci, assistants",
        """
        ai, claude, chatgpt, openai, copilot, perplexity, grok, mistral, deepseek, midjourney, huggingface, notebooklm,
        poe, com.google.android.apps.bard, com.anthropic
        """,
    ),
    PARCELS(
        R.string.topic_parcels, "parcel*, paczk*, przesylk*, kurier*",
        """
        inpost, paczkomat*, dhl, dpd, gls, fedex, ups, furgonetka, paczk*, przesylk*, parcel*, courier*, kurier*,
        aftership, 17track, package tracker, poczta polska, epaka, usps, royal mail, post ag
        """,
    ),
    FINANCE(
        R.string.topic_finance, "financ*, finans*, bank*, pieniadze, money",
        """
        bank, banking, banku, bankowosc, mbank, ipko, iko, pekao, peopay, santander, millennium, citi, citibank, bnp,
        paribas, nest bank, velobank, alior, revolut, n26, monzo, paypal, wallet, portfel, wise, transferwise, blik,
        finan*, budget*, budzet*, wydatki, expense*, kantor*, invest*, inwest*, broker*, makler*, xtb, etoro,
        trading, trading212, degiro, exante, robinhood, interactive brokers, ibkr, gielda, stock, stocks,
        ubezpiecz*, insurance, pzu, warta, allianz, generali, hestia, splitwise, settle up, monefy, ynab, klarna,
        paypo, twisto, zen com, skrill, neteller, western union, currency, waluty, kursy walut, freedom24, bossa, credit agricole, toshl, faktur*, invoice*,
        infakt, fakturownia, pl.ing, pl.pkobp, com.google.android.apps.walletnfcrel
        """,
    ),
    CRYPTO(
        R.string.topic_crypto, "crypto*, krypto*, bitcoin",
        """
        crypto*, krypto*, bitcoin, binance, coinbase, kraken, metamask, ledger live, trezor, coingecko, coinmarketcap,
        bybit, bitget, okx, kucoin, zonda, trust wallet, blockchain, exodus wallet, phantom wallet, ethereum
        """,
        broader = FINANCE,
    ),
    SHOPPING(
        R.string.topic_shopping, "shop*, zakup*, sklep*",
        """
        shop, shopping, shops, sklep, sklepy, zakupy, zakupow, allegro, amazon shopping, ebay, olx, vinted, temu, shein,
        aliexpress, alibaba, zalando, ikea, lidl, aldi, dino, netto, super pharm, superpharm, notino, biedronka, rossmann, zabka, zappka, kaufland, auchan, carrefour,
        decathlon, castorama, leroy merlin, obi, empik, ceneo, pepper, xkom, x kom, media expert, mediaexpert,
        mediamarkt, media markt, morele, euro rtv agd, eobuwie, modivo, reserved, zara, sinsay, ccc, hebe, sephora,
        douglas, action, pepco, dealz, too good to go, etsy, wish, asos, stocard, blix, promocje, gazetki, coupon*,
        kupony, answear, hm, pl.tablica, com.amazon.mshop
        """,
    ),
    FOOD(
        R.string.topic_food, "food, jedz*, restaurac*, kuchnia, przepisy",
        """
        food, foodie, pizza, pizzeria, restaur*, przepis*, recipe*, glovo, wolt, pyszne, lieferando, uber eats,
        ubereats, doordash, deliveroo, just eat, mcdonalds, mcdonald, kfc, starbucks, burger king, subway, costa coffee,
        zahir, dominos, amrest, max burgers, tasty recipes, kuchni*, cookpad, cooking, cookidoo, thermomix, jedzeni*, kwestia smaku, kwestiasmaku,
        lunch, thefork, vivino, untappd, com.ubercab.eats
        """,
    ),
    TRAVEL(
        R.string.topic_travel, "travel*, podroz*, wakacje, wyjazdy, loty",
        """
        booking, airbnb, hotel*, trip, tripadvisor, tripit, travel*, podroz*, wakacje, flight*, flightradar24, airlines,
        airways, klm, emirates, hilton, marriott, accor, ryanair, wizz, wizzair, easyjet, lufthansa, lot polish airlines, skyscanner, kayak, esky, expedia, agoda,
        trivago, vrbo, hostelworld, itaka, tui, rainbow tours, wakacje pl, lotnisko, airport, getyourguide, polarsteps,
        camping*, park4night , com.hcom, pl.lot
        """,
        hints = setOf(ApplicationInfo.CATEGORY_MAPS),
    ),
    ESIM(
        R.string.topic_esim, "esim",
        "esim, esims, airalo, holafly, saily, ubigi, gigsky, yesim, nomad esim, maya mobile",
        broader = TRAVEL,
    ),
    TRANSPORT(
        R.string.topic_transport, "transport, dojazd*, komunikacja miejska, taxi, commute",
        """
        uber, bolt, freenow, free now, itaxi, taxi, lyft, parking*, parkow*, skycash, mobilet, anypark, flowbird,
        autopay, jakdojade, citymapper, moovit, mpk, ztm, koleo, pkp, intercity, polregio, bilkom,
        kolej*, pociag*, train, trains, omio, trafi, trainline, railway, metro, tram, tramwaj*, autobus*, flixbus, blablacar, bus,
        rozklad jazdy, bilet*, e podroznik, epodroznik, lime, limebike, tier, dott, voi, scooter*, hulajnog*, traficar,
        panek, veturilo, nextbike, rower miejski, com.ubercab, ee.mtakso
        """,
        hints = setOf(ApplicationInfo.CATEGORY_MAPS),
    ),
    NAVIGATION(
        R.string.topic_navigation, "nav*, mapy, maps, nawigacj*",
        """
        maps, mapy, mapa, navigation, navigator, nawigacj*, gps, waze, yanosik, here wego, osmand, komoot, sygic, tomtom,
        google earth, organic maps, magic earth, locus, mapa turystyczna, mapy com, wikiloc, alltrails, kompas, compass,
        what3words, geocaching, automapa, android auto, com.google.earth, com.google.android.apps.maps
        """,
        hints = setOf(ApplicationInfo.CATEGORY_MAPS),
    ),
    CAR(
        R.string.topic_car, "car*, samoch*, auto, motoryzacja, paliwo",
        """
        orlen vitay, vitay, shell, circle k, bp, bpme, moya, plugshare, chargemap, greenway, ev charging, ladowark*,
        tesla, bmw, my audi, myaudi, mercedes me, volkswagen, skoda, toyota, mytoyota, kia connect, bluelink, volvo cars,
        ford pass, fordpass, peugeot, renault, obd, obd2, torque, carly, car scanner, fuelio, drivvo, otomoto, autocentrum,
        historia pojazdu, tacho, fuel, paliw*
        """,
        broader = TRANSPORT,
    ),
    COMMUNICATION(
        R.string.topic_communication, "communicat*, komunik*, messag*, wiadomosci, rozmowy, poczta, mail",
        """
        whatsapp, messenger, telegram, signal, viber, skype, discord, slack, wechat, teams, zoom, webex, messages,
        sms, mail, email, gmail, outlook, thunderbird, fairemail, protonmail, dialer, phone, telefon, contacts, kontakty,
        google meet, truecaller, threema, element, matrix, kakaotalk, line messenger, com.google.android.apps.tachyon,
        com.google.android.apps.messaging, com.google.android.apps.meetings, com.google.android.dialer,
        com.google.android.contacts, com.facebook.orca, com.android.mms, com.samsung.android.messaging
        """,
        hints = setOf(ApplicationInfo.CATEGORY_SOCIAL),
    ),
    SOCIAL(
        R.string.topic_social, "social*, spolecz*",
        """
        facebook, instagram, threads, twitter, snapchat, tiktok, linkedin, reddit, pinterest, bluesky, mastodon, bereal,
        tumblr, quora, wykop, tinder, bumble, badoo, hinge, sympatia, dating, randki, vk, weibo, meetup, flickr, clubhouse, lemmy, joe monster,
        9gag, demotywatory, com.zhiliaoapp.musically, com.facebook.katana
        """,
        hints = setOf(ApplicationInfo.CATEGORY_SOCIAL),
    ),
    MUSIC(
        R.string.topic_music, "music, muzyk*, audio, radio, podcast*",
        """
        spotify, music, muzyk*, tidal, deezer, soundcloud, qobuz, bandcamp, shazam, soundhound, radio, tunein, rmf, rmf fm,
        radio zet, eska, tok fm, podcast*, pocket casts, castbox, antennapod, empik music, poweramp, foobar2000, guitar,
        gitara, ultimate guitar, metronom*, yousician, simply piano, tuner, stroik, piano, songsterr, bandlab, fl studio, equalizer,
        com.google.android.apps.youtube.music
        """,
        hints = setOf(ApplicationInfo.CATEGORY_AUDIO),
    ),
    VIDEO(
        R.string.topic_video, "video*, wideo, film*, tv, kino, seriale, vod",
        """
        youtube, netflix, hbo, hbo max, disney, disneyplus, prime video, skyshowtime, canal, canalplus, apple tv, viaplay, cda, cda premium, justwatch, mubi, player pl,
        polsat box, polsat go, tvp vod, tvp, vod, vlc, mx player, plex, kodi, jellyfin, emby, twitch, kick, vimeo, crunchyroll,
        film*, movie*, kino, cinema*, multikino, helios, imdb, letterboxd, trakt, tv time, tv, iptv, video, wideo, com.wbd,
        com.google.android.apps.tv, com.google.android.videos
        """,
        hints = setOf(ApplicationInfo.CATEGORY_VIDEO),
    ),
    NEWS(
        R.string.topic_news, "news, wiadomosci, prasa, gazety",
        """
        news, newsy, onet, interia, wp wiadomosci, gazeta, wyborcza, rzeczpospolita, polityka, tvn24, tvp info, polsat news,
        rmf24, bbc, cnn, reuters, bloomberg, nytimes, new york times, guardian, economist, spiders web, spider s web, feedly, flipboard, inoreader, rss, squid,
        artykuly, magazines
        """,
        hints = setOf(ApplicationInfo.CATEGORY_NEWS),
    ),
    BOOKS(
        R.string.topic_books, "book*, ksiazk*, czyta*, reading, ebook*",
        """
        kindle, legimi, ebook*, book, books, ksiazk*, czytnik, audiobook*, audioteka, storytel, empik go, bookbeat, audible,
        goodreads, lubimyczytac, lubimy czytac, moon reader, moonreader, readera, woblink, librera, pocketbook, bible, biblia,
        pismo swiete, brewiarz, komiks*, comics, manga, wattpad, biblioteka, library, libby
        """,
    ),
    PHOTOS(
        R.string.topic_photos, "photo*, foto*, zdjecia, obrazy, grafika, camera, aparat",
        """
        camera, aparat, kamera, gallery, galeria, photo, photos, photoshop, foto*, zdjeci*, lightroom, snapseed, canva,
        picsart, vsco, gopro, insta360, pixlr, remini, capcut, inshot, kinemaster, davinci resolve, adobe express, creative cloud,
        figma, google lens, obiektyw, gcam, com.google.ar.lens, com.canon, com.adobe.creativeapps
        """,
        hints = setOf(ApplicationInfo.CATEGORY_IMAGE),
    ),
    HEALTH(
        R.string.topic_health, "health, zdrow*, med, medyc*, lekarz*",
        """
        health, healthdata, zdrow*, pacjent*, patient*, lekarz*, doctor*, medic*, medyc*, medicover, luxmed, lux med,
        enel med, znanylekarz, docplanner, halodoctor, mojeikp, ikp, apteka, apteki, pharmacy, lekow, leki, pills, medisafe,
        mytherapy, sleep, sen, period, periodtracker, flo, clue, okres, diet*, calori*, calorie, kalor*, fitatu, myfitnesspal,
        yazio, lifesum, diagnostyka, cronometer, blood pressure, cisnienie, glucose, glukoz*, libre, dexcom, calm, headspace, medytacj*, meditation,
        pulse oximeter, withings, water reminder, quit smoking
        """,
    ),
    SPORT(
        R.string.topic_sport, "sport*, fitness, trening*, silownia, rower, bieganie",
        """
        sport, sports, fitness, fitbit, garmin, strava, workout*, trening*, training, running, run, bieg*, runtastic, runkeeper,
        gym, silownia, hevy, fitbod, onefootball, ride with gps, strong workout, jefit, freeletics, yoga, joga, pilates, zwift, tacx, wahoo, trainerroad, trainingpeaks,
        rouvy, mywhoosh, peloton, cycling, cyclist, kolarstw*, suunto, polar flow, coros, multisport, medicover sport, flashscore,
        livescore, sofascore, livesport, football, pilka nozna, uefa, fifa, nba, ski, skiing, narty, swim, swimming, plywanie,
        golf, tennis, tenis, climbing
        """,
    ),
    SHOOTING(
        R.string.topic_shooting, "shoot*, strzel*, ballist*, balist*, bron",
        """
        shooting, strzel*, ballistic*, balist*, strelok, mantisx, mantis x, hornady, nosler, sierra bullets, federal ammunition,
        geoballistics, applied ballistics, kestrel, shot timer, dry fire, dryfire, reloading, ammo, rifle, pistol, uspsa, ipsc, idpa
        """,
        broader = SPORT,
    ),
    DRONES(
        R.string.topic_drones, "dron*",
        """
        drone*, dron, drony, dronow, dji, uav, uavforecast, litchi, betaflight, skydio, autel, parrot freeflight, droneradar, airmap, airdata,
        ardupilot, qgroundcontrol
        """,
    ),
    NOTES(
        R.string.topic_notes, "note*, notat*, zadania, tasks, todo, planowanie, kalendarz",
        """
        calendar, kalendarz, notion, trello, asana, jira, evernote, onenote, notes, notatki, notatnik, notepad, note, tasks,
        zadania, zadan, todo, to do, todoist, ticktick, any do, obsidian, joplin, standard notes, google keep, simplenote,
        reminder*, przypomni*, habit*, nawyk*, planner, planer, clickup, monday, toggl, clockify, pomodoro, journal, dziennik,
        dyktafon ai, otter, com.google.android.keep, com.microsoft.todos
        """,
        hints = setOf(ApplicationInfo.CATEGORY_PRODUCTIVITY),
    ),
    OFFICE(
        R.string.topic_office, "office, biuro, praca, work, dokumenty, documents",
        """
        docs, dokumenty, documents, sheets, arkusze, slides, prezentacje, word, excel, powerpoint, office, pdf, ilovepdf, acrobat,
        xodo, camscanner, genius scan, adobe scan, skaner dokumentow, document scanner, microsoft lens, officelens, wps office,
        libreoffice, collabora, onlyoffice, docusign, printer, printing, drukark*, brother print, hp smart, epson, canon print,
        mopria, com.google.android.apps.docs.editors, com.hp.printercontrol, com.microsoft.office.officehub
        """,
        hints = setOf(ApplicationInfo.CATEGORY_PRODUCTIVITY),
    ),
    CLOUD(
        R.string.topic_cloud, "cloud, chmura, dyski, nas, backup",
        """
        google drive, amazon drive, koofr, onedrive, skydrive, dropbox, mega, nextcloud, owncloud, synology, synology drive, qnap, qfile, qmanager,
        qsync, qphoto, icedrive, pcloud, proton drive, box, icloud, truenas, unraid, google one, syncthing, resilio, wetransfer, chmura,
        cloud storage, terabox, com.google.android.apps.docs, com.google.android.apps.subscriptions.red
        """,
        broader = OFFICE,
        hints = setOf(ApplicationInfo.CATEGORY_PRODUCTIVITY),
    ),
    SMART_HOME(
        R.string.topic_smart_home, "smart*, dom, home, inteligentny",
        """
        smartthings, google home, home assistant, homeassistant, tuya, smart life, hue, roborock, mi home, mihome, xiaomi home,
        smarthome, smart home, homesmart, home smart, alexa, sonos, ewelink, shelly, tapo, govee, kasa, ring, netatmo, tado, dyson, irobot,
        eufy, ecovacs, dreame, dreamehome, homey, fibaro, supla, aqara, somfy, nuki, reolink, ezviz, hikvision, hik connect, imou, blink,
        smartthinq, thinq, home connect, miele, bosch smart, solar*, fotowoltai*, fronius, growatt, huawei fusionsolar, fusionsolar,
        solaredge, com.google.android.apps.chromecast.app, com.ringapp
        """,
    ),
    DEVICES(
        R.string.topic_devices, "bluetooth, devices, urzadzenia, sluchawki, headphones, zegarki, watch",
        """
        headphones, headset, earbuds, buds, sluchawk*, soundcore, jbl, jabra, sennheiser, bose, beats, marshall bluetooth,
        heymelody, sound connect, songpal, galaxy wearable, wear os, wearable, watch, smartwatch, mi fitness, zepp, amazfit,
        bluetooth, logitech, logi, steelseries, razer, nfc, airtag, tile, chipolo, nothing x, pixel buds
        """,
    ),
    PRINTING_3D(
        R.string.topic_printing_3d, "3d, druk*, cad, print*",
        """
        3d, 3d print*, druk 3d, bambu, bambulab, prusa, prusa3d, octoprint, octoremote, octoapp, octoeverywhere, klipper, mainsail,
        fluidd, mobileraker, obico, creality, anycubic, elegoo, ultimaker, thingiverse, makerworld, makerbot, printables, cults3d,
        filament*, spoolman, cad, autocad, onshape, fusion 360, com.autodesk.fusion, sketchup, tinkercad, freecad, solidworks, grabcad, stl, gcode
        """,
    ),
    EDUCATION(
        R.string.topic_education, "educat*, eduk*, nauk*, learn*, jezyk*, szkola, languages",
        """
        duolingo, mondly, brainly, babbel, memrise, anki, ankidroid, quizlet, busuu, learn, learning, nauka, edukacj*, education, librus,
        vulcan, edziennik, mobidziennik, dictionary, slownik*, course*, kurs, kursy, coursera, udemy, edx, skillshare, khan academy,
        photomath, wolfram*, geogebra, brilliant, translate, translator, translation, tlumacz*, deepl, diki, wikipedia, ted, moodle,
        google classroom, classroom
        """,
    ),
    OFFICIAL(
        R.string.topic_official, "official, urzed*, urzad, administracja, government",
        """
        mobywatel, epuap, ezus, mzus, zus, urzad, skarbowy, podatk*, tax, taxes, podpis elektroniczny, edo app,
        edoreczenia, e doreczenia, karta duzej rodziny, embassy, konsulat, odyseusz, glosowanie, alert rcb, pl.nask.mobywatel, pl.gov
        """,
    ),
    WEATHER(
        R.string.topic_weather, "weather, pogoda, niebo",
        """
        weather, pogoda, pogodynka, windy, windyty, accuweather, yr, meteo, imgw, burze, burza, storm radar, lightning, rainviewer, ventusky,
        rain radar, prognoza, weather forecast, air quality, airly, jakosc powietrza, kanarek, smog, sky map, mapa nieba, stellarium, skyview,
        star walk, sky guide, skysafari, aurora, moon phase*, fazy ksiezyca
        """,
    ),
    TOOLS(
        R.string.topic_tools, "tool*, narzedzia, system, uzytkowe",
        """
        settings, ustawienia, calculator, kalkulator, calc, calces, hiper calc, clock, zegar, budzik, alarm clock, deskclock, my files,
        myfiles, pliki, files, file manager, menedzer plikow, solid explorer, solidexplorer*, total commander, cx file, flashlight,
        latarka, voice recorder, soundrecorder, sound recorder, dyktafon, rejestrator, stopwatch, stoper, timer, unit converter,
        konwerter, converter, qr scanner, qr code, kod qr, barcode, magnifier, lupa, zarchiver, rar, zip, clipboard, schowek,
        com.google.android.apps.nbu.files, com.android.settings
        """,
    ),
    NETWORK(
        R.string.topic_network, "network, siec, vpn, internet, zdalny, remote",
        """
        vpn, nordvpn, surfshark, expressvpn, protonvpn, mullvad, openvpn, wireguard, tailscale, zerotier, cloudflare, warp, anydesk,
        teamviewer, rustdesk, remote desktop, rd client, zdalny pulpit, chrome remote desktop, parsec, moonlight, fing, speedtest, fast speed test,
        pingtools, ping, network*, siec, router, tether, tp link, tplink, deco, mercusys, asus router, fritz, mikrotik, unifi, ubiquiti,
        netgear, linksys, ntfy, adguard, pi hole, unified remote
        """,
        broader = TOOLS,
    ),
    CODING(
        R.string.topic_coding, "dev*, program*, kod, coding, terminal",
        """
        github, gitlab, bitbucket, termux, termius, juicessh, ssh, connectbot, terminal, adb, developer*, stack overflow, acode, replit,
        pydroid*, python, jenkins, postman, sql, regex
        """,
        broader = NETWORK,
    ),
    SECURITY(
        R.string.topic_security, "security, bezpieczen*, hasla, passwords, 2fa",
        """
        1password, onepassword, bitwarden, lastpass, dashlane, keepass*, keepassdx, nordpass, proton pass, enpass, authenticator*, authy, aegis, 2fas,
        2fa, yubico, passwords, password manager, hasla, hasel, menedzer hasel, antivirus, antywirus, bitdefender, malwarebytes, eset,
        avast, norton, kaspersky
        """,
        broader = TOOLS,
    ),
    BROWSERS(
        R.string.topic_browsers, "browser*, przegladar*, internet",
        """
        browser, przegladarka, chrome, firefox, opera, edge, brave, vivaldi, duckduckgo, ecosia, tor browser, samsung internet, kiwi browser,
        com.microsoft.emmx, com.sec.android.app.sbrowser
        """,
        broader = TOOLS,
    ),
    MEASUREMENT(
        R.string.topic_measurement, "measur*, pomiar*, miernik*, czujniki",
        """
        meter, miernik*, measure, measurement, pomiar*, miarka, linijka, ruler, bubble level, bubblelevel, poziomica, spirit level,
        analyzer, analizator, spectrum, spectroid, oscillo*, oscylo*, decibel*, dzwieku, sensor*, czujnik*, phyphox, physics toolbox,
        cpu z, cpuid, aida64, geekbench, antutu, devcheck, multimeter, multimetr, lux meter, thermometer, termometr
        """,
        broader = TOOLS,
    ),
    OPERATOR(
        R.string.topic_operator, "operator*, telekom*",
        """
        t mobile, tmobile, play24, plus online, plusonline, moj orange, orange flex, orange, nju, nju mobile, virgin mobile, heyah, vodafone,
        lycamobile, red bull mobile, verizon, vectra, upc, netia, inea
        """,
    ),
    PERSONALIZATION(
        R.string.topic_personalization, "personali*, wyglad, tapety, wallpapers, motywy, themes",
        """
        launcher, icon pack, paczka ikon, wallpaper*, tapet*, walli, zedge, kwgt, klwp, kustom, themes, motywy, ringtone*, dzwonki, widget,
        widgets, good lock, substratum, com.teslacoilsw
        """,
        broader = TOOLS,
    ),
    ;

    val folderNames = WordMatcher(folderNames.split(','))
    private val packages: List<String>
    private val phrases: List<String>
    private val words: WordMatcher

    init {
        val all = clues.split(',').map(String::trim).filter(String::isNotEmpty)
        packages = all.filter { '.' in it }
        phrases = all.filter { ' ' in it }
        words = WordMatcher(all.filter { '.' !in it && ' ' !in it })
    }

    /** Zero means nothing points to this topic. */
    fun score(app: AppEntry): Int {
        val packageName = app.packageName.lowercase()
        val packageMatch = packages.filter { packageName == it || packageName.startsWith("$it.") }.maxOfOrNull { it.length }
        // The longest name wins, as one app can live under the name of another.
        if (packageMatch != null) return CERTAIN + packageMatch

        val label = " ${app.normalizedLabel} "
        val byPhrase = phrases.count { phrase ->
            if (phrase.endsWith('*')) " ${phrase.dropLast(1)}" in label else " $phrase " in label
        }
        val byLabel = app.labelWords.count(words::matches)
        val byPackage = app.packageWords.drop(1).filterNot(packageNoise::contains).count(words::matches)
        val clues = byPhrase * PHRASE + byLabel * LABEL_WORD + byPackage * PACKAGE_WORD
        return if (clues > 0 && app.systemCategory in hints) clues + HINT else clues
    }

    companion object {
        const val CERTAIN = 1000
        private const val PHRASE = 8
        private const val LABEL_WORD = 5
        private const val PACKAGE_WORD = 3
        private const val HINT = 1
    }
}

/** Whole words, or beginnings of words marked with `*`. */
class WordMatcher(entries: List<String>) {
    private val exact: Set<String>
    private val prefixes: List<String>

    init {
        val (starred, plain) = entries.map(String::trim).filter(String::isNotEmpty).partition { it.endsWith('*') }
        exact = plain.toSet()
        prefixes = starred.map { it.dropLast(1) }
    }

    fun matches(word: String): Boolean = word in exact || prefixes.any(word::startsWith)
}

/** Words that appear in many package names and say nothing about the app. */
private val packageNoise = setOf(
    "com", "org", "net", "app", "apps", "android", "mobile", "google", "samsung", "main", "client", "microsoft",
    "phone", "tv", "ai", "watch", "video", "office", "facebook", "orange", "play", "training", "note", "health",
)

/**
 * The topic of an app, or null when the clues are missing or point to different topics equally.
 * What the author declared as the category does not decide, except for games. Authors choose very
 * broad categories, for example a bank, a printer and a VPN can all be "productivity".
 */
fun findTopic(app: AppEntry): AppTopic? {
    if (app.systemCategory == ApplicationInfo.CATEGORY_GAME) return AppTopic.GAMES
    val scores = AppTopic.entries.map { it to it.score(app) }.filter { it.second > 0 }
    val best = scores.maxOfOrNull { it.second } ?: return null
    return scores.singleOrNull { it.second == best }?.first
}
