package com.jmcomiccu

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.graphics.PathFillType
import androidx.compose.ui.unit.dp

val alertCircleVector: ImageVector by lazy {
    ImageVector.Builder(
        name = "ic_alert_circle",
        defaultWidth = 24.dp,
        defaultHeight = 24.dp,
        viewportWidth = 24.0f,
        viewportHeight = 24.0f,
    )
        .addPath(
            pathData = PathParser().parsePathString("M3,12 A9,9 0 1 1 21,12 A9,9 0 1 1 3,12 Z").toNodes(),
            pathFillType = PathFillType.NonZero,
            fill = SolidColor(Color(0x00000000)),
            stroke = SolidColor(Color(0xFF000000)),
            strokeLineWidth = 2.2f,
            strokeLineCap = StrokeCap.Round,
            strokeLineJoin = StrokeJoin.Round,
        )
        .addPath(
            pathData = PathParser().parsePathString("M12,7.2 L12,13.2").toNodes(),
            pathFillType = PathFillType.NonZero,
            fill = SolidColor(Color(0x00000000)),
            stroke = SolidColor(Color(0xFF000000)),
            strokeLineWidth = 2.2f,
            strokeLineCap = StrokeCap.Round,
            strokeLineJoin = StrokeJoin.Round,
        )
        .addPath(
            pathData = PathParser().parsePathString("M12,16.6 L12,16.7").toNodes(),
            pathFillType = PathFillType.NonZero,
            fill = SolidColor(Color(0x00000000)),
            stroke = SolidColor(Color(0xFF000000)),
            strokeLineWidth = 2.6f,
            strokeLineCap = StrokeCap.Round,
            strokeLineJoin = StrokeJoin.Round,
        )
        .build()
}

val bannerVector: ImageVector by lazy {
    val copyPath = PathParser().parsePathString("M94.50-326.50L94.50-327Q107-333 120.50-333L120.50-333Q133.50-333 145-327L145-327L145-326.50Q185.50-301 188.50-253L188.50-253Q190.50-239 181.50-232.50L181.50-232.50Q174-237 156.25-268.25Q138.50-299.50 121.50-304L121.50-304Q110.50-302.50 98-288.25Q85.50-274 80.50-264.50L80.50-264.50Q70-241 63.25-201Q56.50-161 56.50-134.50L56.50-134.50Q56-116 62-79.75Q68-43.50 90-39.50L90-39.50Q95.50-39.50 100-42L100-42L100-42.50Q112-49 130.25-65.50Q148.50-82 158.50-92.50L158.50-92.50Q171-107.50 189.75-133.25Q208.50-159 225.50-162L225.50-162Q245-160 248-140.50L248-140.50Q242.50-120 196-73.75Q149.50-27.50 127-13L127-13Q110-3 90-2.50L90-2.50Q48-6 32.75-46.75Q17.50-87.50 18.50-123L18.50-123Q18.50-154.50 24.75-195Q31-235.50 41-265.50L41-265.50Q46.50-280 63.50-299.50Q80.50-319 94.50-326.50L94.50-326.50ZM343-201L343-201Q359-199 373.25-179.75Q387.50-160.50 395-146L395-146Q406.50-126 404-102.50L404-102.50Q404-69 386.25-36.50Q368.50-4 332-1.50L332-1.50Q300-3.50 286.50-29.25Q273-55 273.50-83.50L273.50-83.50Q273.50-115.50 290.25-156.25Q307-197 343-201ZM329-165.50L329-165L324-156.50L324-156Q317.50-144.50 313.25-125Q309-105.50 309-92L309-92Q309-81 314.50-60.75Q320-40.50 333-38L333-38Q345-41 353.25-66.50Q361.50-92 362-104L362-104Q359-141.50 329-165.50L329-165.50ZM488.50-188.50L488.50-189Q494.50-197 503.50-200L503.50-200Q517.50-199 522.75-185Q528-171 527.50-159L527.50-159Q526.50-147.50 531.50-140L531.50-140Q538.50-143 569-164.25Q599.50-185.50 621-188.50L621-188.50Q652-186.50 649.50-154.50L649.50-154.50Q649-126.50 634.25-65.50Q619.50-4.50 594.50 2.50L594.50 2.50Q577-0.50 558.50-25.75Q540-51 530-65L530-65L530-63.50Q525-32 526.25 39.25Q527.50 110.50 504 119L504 119Q488 117.50 486.50 100Q485 82.50 486 70L486 70Q490.50-47 494.50-164L494.50-164Q490-158.50 479-145.50Q468-132.50 464-129.50L464-129.50L464-128.50Q460.50-122 454.50-120L454.50-120Q451-121 451.50-125L451.50-125Q453-136.50 466.50-157.75Q480-179 488.50-188.50L488.50-188.50ZM611.50-148L611.50-148Q611.50-151.50 610.50-155L610.50-155Q598.50-152.50 566.50-131.75Q534.50-111 530.50-96L530.50-96Q531.50-88 539-84.50L539-84.50Q564.50-65 586-42.50L586-42.50Q587.50-49 598.75-89.50Q610-130 611.50-148ZM488.50-192.50L488.50-189L488-188.50L488.50-192.50ZM696-205L696-205Q731-200 741-161.50Q751-123 754.50-111L754.50-111L754.50-112Q762.50-128.50 780.75-162.25Q799-196 814.50-200L814.50-200Q824.50-198.50 831-190L831-190Q837.50-170 841.25-61.50Q845 47 845 84.50L845 84.50Q847.50 116.50 818.50 121L818.50 121Q811 121 805 117.50L805 117.50Q791.50 106.50 757 63Q722.50 19.50 718 7.50L718 7.50Q718 6 719.50 6L719.50 6Q737.50 8.50 765 32.50Q792.50 56.50 805 69.50L805 69.50L805 67.50Q803.50 27.50 802.50-12.50L802.50-12.50Q803.50-62 799-111L799-111Q798-116 798-120.50L798-120.50Q790.50-107 772.25-79.25Q754-51.50 737.50-48.50L737.50-48.50Q719.50-49.50 718.75-64Q718-78.50 719.50-92.50L719.50-92.50Q719.50-105 717-128Q714.50-151 709.50-161.50L709.50-161.50Q689.50-188 681-190L681-190Q679.50-192 679.50-194.50L679.50-194.50Q683.50-205.50 696-205ZM962.50-326.50L962.50-327Q975-333 988.50-333L988.50-333Q1001.50-333 1013-327L1013-327L1013-326.50Q1053.50-301 1056.50-253L1056.50-253Q1058.50-239 1049.50-232.50L1049.50-232.50Q1042-237 1024.25-268.25Q1006.50-299.50 989.50-304L989.50-304Q978.50-302.50 966-288.25Q953.50-274 948.50-264.50L948.50-264.50Q938-241 931.25-201Q924.50-161 924.50-134.50L924.50-134.50Q924-116 930-79.75Q936-43.50 958-39.50L958-39.50Q963.50-39.50 968-42L968-42L968-42.50Q980-49 998.25-65.50Q1016.50-82 1026.50-92.50L1026.50-92.50Q1039-107.50 1057.75-133.25Q1076.50-159 1093.50-162L1093.50-162Q1113-160 1116-140.50L1116-140.50Q1110.50-120 1064-73.75Q1017.50-27.50 995-13L995-13Q978-3 958-2.50L958-2.50Q916-6 900.75-46.75Q885.50-87.50 886.50-123L886.50-123Q886.50-154.50 892.75-195Q899-235.50 909-265.50L909-265.50Q914.50-280 931.50-299.50Q948.50-319 962.50-326.50L962.50-326.50ZM1167.50-197.50L1167.50-197.50Q1187.50-194.50 1187.50-150.25Q1187.50-106 1186-58L1186-58L1186.50-53Q1196-76 1218.25-127.50Q1240.50-179 1258.50-185L1258.50-185Q1277-184 1278.50-164.50L1278.50-164.50Q1281-139 1281-109Q1281-79 1287.50-55.50L1287.50-55.50Q1289.50-52 1289.50-48L1289.50-48Q1295.50-52 1311.75-63.50Q1328-75 1330.50-76.50L1330.50-76.50Q1338.50-71.50 1337-60.50L1337-60.50Q1336-42.50 1320.25-29.25Q1304.50-16 1287-15.50L1287-15.50Q1263-17 1253.50-37.25Q1244-57.50 1242-78.50L1242-78.50Q1241-84.50 1240.50-90L1240.50-90Q1234.50-71 1219-39Q1203.50-7 1182-3.50L1182-3.50Q1162.50-4.50 1157-19.25Q1151.50-34 1152-50L1152-50Q1156-115.50 1159.50-181L1159.50-181Q1157.50-194 1167.50-197.50Z").toNodes()
    val fillGradient = Brush.linearGradient(
        colors = listOf(Color(0xFFFFFFFF), Color(0xFFE8F5FF), Color(0xFF8FD4FF)),
        start = Offset(0f, 0f),
        end = Offset(0f, 534.00f),
    )
    val strokeGradient = Brush.linearGradient(
        colors = listOf(Color(0xFF66D9FF), Color(0xFF2F7BFF)),
        start = Offset(0f, 0f),
        end = Offset(1398.80f, 534.00f),
    )
    val glowColor = Color(0xFF2F7BFF)
    ImageVector.Builder(
        name = "ic_banner_copycu",
        defaultWidth = 300.dp,
        defaultHeight = 114.53.dp,
        viewportWidth = 1398.80f,
        viewportHeight = 534.00f,
    )
        .addGroup(translationX = 21.56f, translationY = 373.00f)
        .addPath(
            pathData = copyPath,
            pathFillType = PathFillType.NonZero,
            fill = null,
            stroke = SolidColor(glowColor),
            strokeAlpha = 0.35f,
            strokeLineWidth = 30f,
            strokeLineCap = StrokeCap.Round,
            strokeLineJoin = StrokeJoin.Round,
        )
        .addPath(
            pathData = copyPath,
            pathFillType = PathFillType.NonZero,
            fill = null,
            stroke = strokeGradient,
            strokeLineWidth = 12f,
            strokeLineCap = StrokeCap.Round,
            strokeLineJoin = StrokeJoin.Round,
        )
        .addPath(
            pathData = copyPath,
            pathFillType = PathFillType.NonZero,
            fill = fillGradient,
            stroke = strokeGradient,
            strokeLineWidth = 3f,
            strokeLineCap = StrokeCap.Round,
            strokeLineJoin = StrokeJoin.Round,
        )
        .clearGroup()
        .build()
}
