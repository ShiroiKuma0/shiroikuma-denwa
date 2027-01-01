package org.fossify.phone.helpers

import java.util.Locale

/**
 * The country a phone number belongs to: the same tables as 白い熊 臨電話's `SkCountry`, so that both
 * apps name the same country for a number and show the same flag. Change them in both.
 *
 * Only a number written with its country code (`+` or `00`) is placed. Longest prefix wins; the shared
 * code +1 is told apart by its area code, and +7 is Kazakhstan before a 6 or a 7, Russia otherwise.
 *
 * The flags are bundled images, one per country of these tables: `python3 tools/flags.py` reads the
 * tables from this file, draws the images and writes `CountryFlags.kt`. Run it when a country is added.
 */
@Suppress("MagicNumber") // calling codes are one to three digits, area codes three
object NumberCountry {
    private val CODES: Map<String, String> = (
        "1:US 7:RU 20:EG 27:ZA 30:GR 31:NL 32:BE 33:FR 34:ES 36:HU 39:IT 40:RO 41:CH 43:AT " +
            "44:GB 45:DK 46:SE 47:NO 48:PL 49:DE 51:PE 52:MX 53:CU 54:AR 55:BR 56:CL 57:CO " +
            "58:VE 60:MY 61:AU 62:ID 63:PH 64:NZ 65:SG 66:TH 81:JP 82:KR 84:VN 86:CN 90:TR " +
            "91:IN 92:PK 93:AF 94:LK 95:MM 98:IR 211:SS 212:MA 213:DZ 216:TN 218:LY 220:GM " +
            "221:SN 222:MR 223:ML 224:GN 225:CI 226:BF 227:NE 228:TG 229:BJ 230:MU 231:LR " +
            "232:SL 233:GH 234:NG 235:TD 236:CF 237:CM 238:CV 239:ST 240:GQ 241:GA 242:CG " +
            "243:CD 244:AO 245:GW 248:SC 249:SD 250:RW 251:ET 252:SO 253:DJ 254:KE 255:TZ " +
            "256:UG 257:BI 258:MZ 260:ZM 261:MG 262:RE 263:ZW 264:NA 265:MW 266:LS 267:BW " +
            "268:SZ 269:KM 291:ER 297:AW 298:FO 299:GL 350:GI 351:PT 352:LU 353:IE 354:IS " +
            "355:AL 356:MT 357:CY 358:FI 359:BG 370:LT 371:LV 372:EE 373:MD 374:AM 375:BY " +
            "376:AD 377:MC 378:SM 380:UA 381:RS 382:ME 383:XK 385:HR 386:SI 387:BA 389:MK " +
            "420:CZ 421:SK 423:LI 501:BZ 502:GT 503:SV 504:HN 505:NI 506:CR 507:PA 509:HT " +
            "591:BO 592:GY 593:EC 595:PY 597:SR 598:UY 670:TL 673:BN 675:PG 676:TO 679:FJ " +
            "685:WS 850:KP 852:HK 853:MO 855:KH 856:LA 880:BD 886:TW 960:MV 961:LB 962:JO " +
            "963:SY 964:IQ 965:KW 966:SA 967:YE 968:OM 970:PS 971:AE 972:IL 973:BH 974:QA " +
            "975:BT 976:MN 977:NP 992:TJ 993:TM 994:AZ 995:GE 996:KG 998:UZ " +
            "246:IO 247:AC 290:SH 500:FK 508:PM 590:GP 594:GF 596:MQ 599:CW 672:NF 674:NR " +
            "677:SB 678:VU 680:PW 681:WF 682:CK 683:NU 686:KI 687:NC 688:TV 689:PF 690:TK " +
            "691:FM 692:MH"
        ).split(' ').associate { it.substringBefore(':') to it.substringAfter(':') }

    /** The area codes of +1 that are not the United States. */
    private val NORTH_AMERICA: Map<String, String> = (
        "CA:204,226,236,249,250,257,263,289,306,343,354,365,367,368,382,403,416,418,428,431,437," +
            "438,450,468,474,506,514,519,548,579,581,584,587,604,613,639,647,672,683,705,709,742," +
            "753,778,780,782,807,819,825,867,873,879,902,905,942 " +
            "BS:242 BB:246 AI:264 AG:268 VG:284 VI:340 KY:345 BM:441 GD:473 TC:649 JM:658,876 " +
            "MS:664 MP:670 GU:671 AS:684 SX:721 LC:758 DM:767 VC:784 PR:787,939 " +
            "DO:809,829,849 TT:868 KN:869"
        ).split(' ').flatMap { entry ->
        entry.substringAfter(':').split(',').map { it to entry.substringBefore(':') }
    }.toMap()

    /** Where 白い熊's own lines are: a number of this country is not a foreign one. */
    const val HOME = "CZ"

    /** The digits of [number] with their country code, or empty when it is not written with one. */
    private fun internationalDigits(number: String?): String {
        val trimmed = number?.trim().orEmpty()
        val digits = when {
            trimmed.startsWith("+") -> trimmed.drop(1)
            trimmed.startsWith("00") -> trimmed.drop(2)
            else -> return ""
        }.filter { it.isDigit() }
        return if (digits.length < 7) "" else digits
    }

    /** Whether [number] is written as an international number at all, known country or not. */
    fun isInternational(number: String?): Boolean = internationalDigits(number).isNotEmpty()

    /**
     * The country of [number] as its two-letter code, or empty when it is not an international
     * number we can place — a SIP user name, a short code, a national number without its country
     * code.
     */
    fun regionOf(number: String?): String {
        val digits = internationalDigits(number)
        if (digits.isEmpty()) return ""
        for (length in 3 downTo 1) {
            val region = CODES[digits.take(length)] ?: continue
            return when (region) {
                "US" -> NORTH_AMERICA[digits.drop(1).take(3)] ?: region
                "RU" -> if (digits.getOrNull(1) in listOf('6', '7')) "KZ" else region
                else -> region
            }
        }
        return ""
    }

    /** The name of [region] in the phone's language. */
    fun displayName(region: String): String =
        if (region.isEmpty()) "" else Locale("", region).getDisplayCountry(Locale.getDefault())

    /** Every country the tables know, with its calling code; for the picker. */
    fun all(): Map<String, String> {
        val found = HashMap<String, String>()
        for ((code, region) in CODES) found[region] = code
        for ((area, region) in NORTH_AMERICA) {
            if (region == "CA") found[region] = "1" else found.putIfAbsent(region, "1 $area")
        }
        found["KZ"] = "7"
        return found
    }
}
