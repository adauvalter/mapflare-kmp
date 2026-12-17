package com.dauvalter.mapflare.sample.courier

import com.dauvalter.mapflare.core.LatLng
import com.dauvalter.mapflare.core.Route
import com.dauvalter.mapflare.core.decodePolyline
import kotlin.math.PI
import kotlin.math.cos
import kotlin.random.Random

/** An invented courier on a real way through Berlin. Tells its place every few seconds and never exactly. */
internal class Courier(val route: Route) {
    /** When it arrives, in seconds. */
    val duration: Int = generateSequence(0) { it + 1 }.first { distanceAt(it) >= route.length }

    fun reportAt(second: Int): LatLng {
        val place = route.positionAt(distanceAt(second))
        val noise = Random(second)
        return LatLng(
            place.latitude + noise.nextDouble(-NOISE, NOISE) / METERS_PER_DEGREE,
            place.longitude + noise.nextDouble(-NOISE, NOISE) / METERS_PER_DEGREE / cos(place.latitude * PI / 180),
        )
    }

    /** It stops at some traffic lights. */
    private fun distanceAt(second: Int): Double {
        val round = DRIVE_SECONDS + STOP_SECONDS
        return (second / round * DRIVE_SECONDS + (second % round).coerceAtMost(DRIVE_SECONDS)) * SPEED
    }

    companion object {
        const val REPORT_SECONDS = 3

        /** Metres per second. */
        const val SPEED = 14.0

        private const val DRIVE_SECONDS = 60
        private const val STOP_SECONDS = 9
        private const val NOISE = 7.0
        private const val METERS_PER_DEGREE = 111_320.0
    }
}

internal val courier = Courier(Route(decodePolyline(ROUTE)))

/** Made with OpenStreetMap data, © OpenStreetMap contributors. */
private const val ROUTE =
    """wej_Isl}pAC?y@Gk@CAAI?a@CUAAAECEEEEDUBKRw@FSl@aCR{@H]BE@GNm@Y?Qp@AFk@zBMd@Mf@]vACJOj@Kf@CHUz@]tAI\CJ""" +
        """ELQr@URUPQJC@EBC@OJMFq@\SPm@ZMFIDCBg@XQJYNm@ZOFEBKFQHMHWNIDYNEBKDMHQHMHOHULOHUJMH]NCBUJMFEBUNOHSJk@Z""" +
        """C@QJOF}@f@s@^EB[PULE@i@Xe@VEBIDKFaAh@WNMFQJKDULOHe@XEB[NQDeB~@EBEBO^MLST??IFIDEDIDSJUJOJ[XU@C@_@RYLc""" +
        """@VwDfBk@VSF[LKDEBGBG@KBK?C?G?I@OFCEIKIEGCG?I?IBIFEHGJCJCLALAN?NKDGDGBE@E@E?C?EAGCUOQMGEA?[SCCAACAKIE""" +
        """CQKc@YMIWQGESKMKIEIESMKIMISKG^AHADGVIb@CTCHAJMp@Ib@I`@Mt@GVUvAKf@G^CJGRGNGLGJM`@Mh@I^ADCRG^Gd@CVAV?B""" +
        """ADBXAJCHCLGZKl@UlA?BKd@Q`AG^GXKl@I`@CJEVEVETCHShAGN?@ADAB?BC\CPMj@?@?@GXCFAFICA?G@KBKFIJCLCN@TDXDPHN""" +
        """CHAFENCLABETG\GZG`@EPAHCJAHMp@]nBSbAId@G\AFAB[fBKh@EXWxAUjA]hBCPG^GZCNMl@AHSfAu@dEk@|CAHI`@CPIb@CPGV""" +
        """EXI\Ib@EXMn@g@nCMp@Y|ACPENG^ETCNKf@Ib@Mt@ABAFGb@Gf@AFABAJAN?L?P?X@L@v@@N@l@@Z@HHhDDrA@`@DjB@X?N?D@^@""" +
        """X@L?TDrAD~A@b@@b@@V?JBf@@^?LB|@BhA@VDpA@p@@J@^QBG?C@YBO@a@DK@A?QIM@WDE@??MJOBE?i@F{ALC?SBK@E?}@Hk@F]""" +
        """DC?M@O@A@G?MKA@a@BOBGBUNC?Q@I@A?C@U@UGC?E@mAJk@FC?OLMBE?UBA?eBNG@OBM@QBE?_CRC@M@O@A?kCTA?OBQIE@E?m@F""" +
        """O@MLQ@YBA@C?SBQBE?A@a@BSGWBYBA?OLG@E?M@OBE?aAHWB_BLE?C@E?UB[D[BSBE?C@C?E?c@FsALC@M@K@C?aAJSBK@S@OOG?""" +
        """I@A?_@DC?C?wBPC@C?C@QJI@mAJ??UBEH?@A?Q@G@E@U@m@FG@I@aBNG@k@FG@SBA?wALQBE@G?K@aADc@@}@Fu@DC?C?a@B[@E?""" +
        """C?gAF}@JA?[Do@Fi@F_@BeALSBO@ODA@UDA?ODE@GBC?uBNE?OAKCM@KD_@f@MPY\m@x@A@GHAHCLOPMNOTSV_@f@e@h@KPACCSC""" +
        """MUuAAI?CEWOy@E[AI[oBAKEQSwAAIGUGYACQgAWcBEYO}@CWCYe@yCMw@a@kCESEQIJEHCBg@r@q@|@iA~AKJ"""
