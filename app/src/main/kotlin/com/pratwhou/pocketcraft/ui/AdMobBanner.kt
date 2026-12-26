package com.pratwhou.pocketcraft.ui

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import com.google.android.gms.ads.AdRequest
import com.google.android.gms.ads.AdSize
import com.google.android.gms.ads.AdView
import com.pratwhou.pocketcraft.ui.theme.VeltTheme

/**
 * Google AdMob Banner shown ONLY in Free Mode.
 * Paid key holders (Ad-Free Pro) never load or display this composable.
 * Replace BANNER_UNIT_ID with your live AdMob Banner Unit ID from admob.google.com when ready.
 */
object VeltAdIds {
    const val BANNER_UNIT_ID = "ca-app-pub-3940256099942544/6300978111"
    const val DISCORD_INVITE_URL = "https://discord.gg/Ag4sQKkfqE"
}

@Composable
fun AdMobBannerBar(onRemoveAds: () -> Unit) {
    val context = LocalContext.current
    val c = VeltTheme.colors
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(c.canvas)
    ) {
        HorizontalDivider(thickness = 1.dp, color = c.hairline)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 4.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text("FREE VERSION · SUPPORTED BY ADS", color = c.inkMuted, fontSize = 9.5.sp)
            Surface(
                modifier = Modifier
                    .clip(RoundedCornerShape(2.dp))
                    .clickable {
                        runCatching {
                            context.startActivity(
                                Intent(Intent.ACTION_VIEW, Uri.parse(VeltAdIds.DISCORD_INVITE_URL))
                                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                            )
                        }
                        onRemoveAds()
                    },
                color = c.accentBg,
                border = BorderStroke(1.dp, c.accent.copy(alpha = 0.55f)),
                shape = RoundedCornerShape(2.dp)
            ) {
                Text(
                    text = "BUY AD-FREE",
                    color = c.accent,
                    fontSize = 9.5.sp,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                )
            }
        }
        AndroidView(
            modifier = Modifier.fillMaxWidth(),
            factory = { ctx ->
                runCatching {
                    AdView(ctx).apply {
                        setAdSize(AdSize.BANNER)
                        adUnitId = VeltAdIds.BANNER_UNIT_ID
                        loadAd(AdRequest.Builder().build())
                    }
                }.getOrElse {
                    android.view.View(ctx)
                }
            }
        )
    }
}
