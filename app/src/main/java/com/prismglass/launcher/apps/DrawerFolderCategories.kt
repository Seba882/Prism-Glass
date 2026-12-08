package com.prismglass.launcher.apps

import com.prismglass.launcher.ai.CATEGORY_ACCESSIBILITY
import com.prismglass.launcher.ai.CATEGORY_AUDIO
import com.prismglass.launcher.ai.CATEGORY_GAME
import com.prismglass.launcher.ai.CATEGORY_IMAGE
import com.prismglass.launcher.ai.CATEGORY_MAPS
import com.prismglass.launcher.ai.CATEGORY_NEWS
import com.prismglass.launcher.ai.CATEGORY_PRODUCTIVITY
import com.prismglass.launcher.ai.CATEGORY_SOCIAL
import com.prismglass.launcher.ai.CATEGORY_VIDEO
import com.prismglass.launcher.ai.FolderNames

/** The user's Microsoft Launcher folders, arranged in the app drawer. */
internal enum class DrawerFolderCategory(val title: String, val formerTitle: String? = null) {
    DOCUMENTS("Dokumenty"), HOME("Dom"), WORK("Firma"), GOOGLE("Google"), GAMES("Gry"),
    IT("IT i sieci", "IT"), FOOD("Jedzenie"), CAMPER("Kamper"), TRANSPORT("Transport", "Komunikacja"), CHAT("Komunikatory"),
    MFA("MFA"), MICROSOFT("Microsoft"), TOOLS("Narzędzia systemowe", "Narzędzia"), LEARNING("Nauka"), PLAYERS("Odtwarzacze"),
    PAYMENTS("Płatności"), PORTALS("Wiadomości i portale", "Portale"), OTHER("Różne"), STORES("Sklepy stacjonarne", "Sklepy"),
    ONLINE_SHOPS("Zakupy online", "Sklepy Internetowe"), SPYROSOFT("SpyroSoft"), SERVICES("Usługi");

    companion object {
        val titles = entries.map { it.title }
        val renamedTitles = entries.mapNotNull { category -> category.formerTitle?.let { it to category.title } }.toMap()

        private val packageRules = linkedMapOf(
            SPYROSOFT to listOf("com.spyrosoft", "pl.spyrosoft"),
            GOOGLE to listOf("com.google", "com.android.vending"),
            MICROSOFT to listOf("com.microsoft", "com.skype"),
            MFA to listOf("com.beemdevelopment.aegis", "com.authy", "org.fedorahosted.freeotp", "com.duosecurity.duomobile", "io.ente.auth"),
            DOCUMENTS to listOf("pl.nask.mobywatel", "pl.gov.mf.eurzad", "com.adobe.reader", "com.docusign"),
            HOME to listOf("io.homeassistant", "cloud.mspa", "com.bambulab", "com.tuya", "com.xiaomi.smarthome", "com.philips.lighting.hue2", "com.shelly"),
            WORK to listOf("com.linkedin.android", "com.slack", "com.workday", "com.atlassian.android.jira.core"),
            FOOD to listOf("com.ubercab.eats", "com.mcdonaldsapp", "com.wolt", "com.glovo", "com.bolt.delivery", "com.pyszne"),
            CAMPER to listOf("com.park4night", "com.campercontact"),
            TRANSPORT to listOf("com.ubercab", "ee.mtakso.client", "com.myway", "com.jakdojade.pl.android", "com.flixbus", "com.apcoa"),
            CHAT to listOf("com.whatsapp", "org.thoughtcrime.securesms", "org.telegram", "com.facebook.orca", "com.discord", "com.viber.voip", "com.android.messaging", "com.samsung.android.messaging", "com.snapchat.android"),
            PAYMENTS to listOf("com.revolut", "com.paypal", "pl.pkobp.iko", "pl.mbank", "pl.ing.mojeing", "pl.blik", "com.klarna"),
            PLAYERS to listOf("com.spotify", "org.videolan.vlc", "org.jellyfin.mobile", "com.stremio", "com.netflix", "com.plexapp", "com.mxtech"),
            LEARNING to listOf("com.duolingo", "org.khanacademy", "com.anki", "com.coursera", "com.udemy"),
            PORTALS to listOf("com.reddit", "pl.onet", "pl.wp", "com.rssreader", "com.instagram", "com.facebook.katana", "com.twitter.android", "com.zhiliaoapp.musically"),
            STORES to listOf("pl.lidl", "pl.jeronimo", "com.zabka", "pl.rossmann", "com.kaufland", "com.carrefour"),
            ONLINE_SHOPS to listOf("pl.allegro", "com.amazon.mShop", "com.alibaba.aliexpresshd", "com.einnovation.temu", "com.vinted"),
            SERVICES to listOf("pl.inpost", "com.inpost", "com.dhl", "com.ups", "com.dpd"),
            IT to listOf("com.termux", "com.github.android", "com.tailscale.ipn", "com.wireguard", "com.cloudflare.onedotonedotonedotone"),
            TOOLS to listOf("com.android.settings", "com.android.camera", "com.android.calculator2", "com.android.deskclock", "com.cxinventor.file.explorer"),
        )

        private val labelRules = linkedMapOf(
            SPYROSOFT to listOf("spyrosoft"),
            GOOGLE to listOf("google", "gmail", "youtube", "family link"),
            MICROSOFT to listOf("microsoft", "onedrive", "outlook", "excel", "powerpoint"),
            MFA to listOf("authenticator", "2fa", "mfa", "uwierzytelnianie", "freeotp", "authy", "aegis"),
            DOCUMENTS to listOf("mobywatel", "pdf", "dokumenty", "docusign", "e urzad"),
            CAMPER to listOf("kamper", "camper", "camping", "park4night", "caravan"),
            FOOD to listOf("uber eats", "jedzenie", "mcdonald", "food", "wolt", "glovo", "restauracja"),
            HOME to listOf("home assistant", "smart home", "shelly", "mspa", "bambu handy", "smart life", "tuya"),
            TRANSPORT to listOf("uber", "bolt", "ferries", "parking", "jakdojade", "bilet", "pociag", "taxi"),
            CHAT to listOf("signal", "telegram", "whatsapp", "messenger", "sms", "messages", "viber", "chat"),
            PAYMENTS to listOf("portfel", "wallet", "bank", "paypal", "revolut", "blik", "platnosci"),
            PLAYERS to listOf("odtwarzacz", "player", "jellyfin", "stremio", "iptv", "spotify", "netflix"),
            LEARNING to listOf("anatomy", "duolingo", "flowkey", "fluentbe", "nauka", "learn", "kursy"),
            GAMES to listOf("gry", "game", "games", "szachy", "chess"),
            PORTALS to listOf("wiadomosci rss", "news", "reddit", "onet", "wykop"),
            STORES to listOf("lidl", "biedronka", "zabka", "rossmann", "kaufland", "carrefour"),
            ONLINE_SHOPS to listOf("allegro", "amazon shopping", "aliexpress", "temu", "vinted", "store", "sklep online"),
            SERVICES to listOf("inpost", "paczkomat", "kurier", "parcel", "dhl", "dpd", "serwis"),
            IT to listOf("ssh", "rdp", "vpn", "github", "terminal", "sieci", "ping", "atvtools"),
            TOOLS to listOf("ustawienia", "settings", "kalkulator", "calculator", "aparat", "camera", "latarka", "file explorer", "scanner"),
        )

        private val bankPackages = setOf("com.getingroup.mobilebanking", "softax.pekao.powerpay")
        private val bankAliases = listOf("velobank", "velo bank", "peopay", "iko", "mbank", "moje ing")

        private val specificPackages = mapOf(
            "com.ingka.ikea.app" to STORES,
            "pl.zabka.apb2c" to STORES,
            "com.ikea.inter.homesmart.system2" to HOME,
            "com.okta.android.auth" to MFA,
            "com.google.android.apps.authenticator2" to MFA,
            "com.azure.authenticator" to MFA,
            "com.kfc_polska" to FOOD,
            "com.mcdonalds.mobileapp" to FOOD,
            "com.shell.sitibv.retail" to TRANSPORT,
        )

        // Match the names Android shows under the icons. Specific products such as
        // IKEA Home smart and ORLEN Paczka have different uses from the parent brand.
        private val specificNames = mapOf(
            PLAYERS to listOf("radio uk", "uk radio", "uk radios", "radio fm uk", "radio united kingdom"),
            HOME to listOf("ikea home smart"),
            STORES to listOf("ikea", "zappka"),
            MFA to listOf("okta verify", "google authenticator", "microsoft authenticator"),
            FOOD to listOf("kfc", "mcdonald", "mcdonalds", "mc donald s"),
            SERVICES to listOf("orlen paczka"),
            TRANSPORT to listOf("bpme", "bp me", "bp pulse", "bp polska", "orlen vitay", "orlen pay",
                "shell clubsmart", "shell recharge", "shell polska", "mol move", "mol plugee"),
        )
        private val specificExactNames = mapOf(
            "verify" to MFA,
            "bp" to TRANSPORT,
            "orlen" to TRANSPORT,
            "shell" to TRANSPORT,
            "mol" to TRANSPORT,
        )

        const val RULE_REVISION = 2

        fun classify(label: String, packageName: String, androidCategory: Int, isWork: Boolean): DrawerFolderCategory =
            classifyAtRevision(label, packageName, androidCategory, isWork, RULE_REVISION)

        private fun classifyAtRevision(label: String, packageName: String, androidCategory: Int, isWork: Boolean,
            revision: Int): DrawerFolderCategory {
            val normalizedPackage = packageName.lowercase()
            val normalizedName = FolderNames.normalize(label)
            val words = " $normalizedName "
            if (revision >= 2) {
                val specific = specificPackages[normalizedPackage] ?: specificExactNames[normalizedName]
                    ?: specificNames.entries.firstOrNull { (_, names) -> names.any { " $it " in words } }?.key
                if (specific != null && (!isWork || specific == MFA)) return specific
            }
            val byPackage = packageRules.entries.firstOrNull { (_, prefixes) ->
                prefixes.any { packageName.equals(it, ignoreCase = true) || packageName.startsWith("$it.", ignoreCase = true) }
            }?.key
            if (byPackage == SPYROSOFT || byPackage == GOOGLE || byPackage == MICROSOFT) return byPackage
            if (isWork) return WORK
            if (byPackage != null) return byPackage
            val includeBankAliases = revision >= 1
            if (includeBankAliases && normalizedPackage in bankPackages) return PAYMENTS
            return labelRules.entries.firstOrNull { (category, names) ->
                names.any { " $it " in words } || (category == PAYMENTS && includeBankAliases && bankAliases.any { " $it " in words })
            }?.key ?: when (androidCategory) {
                CATEGORY_GAME -> GAMES
                CATEGORY_AUDIO, CATEGORY_VIDEO -> PLAYERS
                CATEGORY_MAPS -> TRANSPORT
                CATEGORY_SOCIAL -> CHAT
                CATEGORY_NEWS -> PORTALS
                CATEGORY_PRODUCTIVITY, CATEGORY_ACCESSIBILITY, CATEGORY_IMAGE -> TOOLS
                else -> OTHER
            }
        }

        /** Compare against the rules that last ran on this layout, for a narrow, one-time correction. */
        fun previousFolder(label: String, packageName: String, androidCategory: Int, isWork: Boolean,
            fromRevision: Int, current: DrawerFolderCategory): String? {
            if (fromRevision >= RULE_REVISION) return null
            val previous = classifyAtRevision(label, packageName, androidCategory, isWork, fromRevision)
            if (current == PAYMENTS && (fromRevision > 0 || previous != OTHER && previous != TOOLS)) return null
            return previous.takeUnless { it == current }?.title
        }
    }
}
