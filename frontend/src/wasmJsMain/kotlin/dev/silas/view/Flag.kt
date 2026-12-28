package dev.silas.view

import androidx.compose.foundation.Image
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import dev.silas.resources.Res
import dev.silas.resources.allDrawableResources
import org.jetbrains.compose.resources.ExperimentalResourceApi
import org.jetbrains.compose.resources.painterResource

/** The flag of the country with the ISO 3166-1 alpha-2 [countryCode], nothing if there is none for it. */
private val shape = RoundedCornerShape(2.dp)

@OptIn(ExperimentalResourceApi::class)
@Composable
fun Flag(
    countryCode: String?,
    modifier: Modifier = Modifier,
) {
    val flag = countryCode?.let { Res.allDrawableResources["flag_${it.lowercase()}"] } ?: return
    Image(
        painter = painterResource(flag),
        contentDescription = countryCode,
        contentScale = ContentScale.Crop,
        modifier =
            modifier
                .size(width = 24.dp, height = 16.dp)
                .clip(shape)
                // flags with a white edge would otherwise bleed into a light background
                .border(Dp.Hairline, MaterialTheme.colorScheme.outlineVariant, shape),
    )
}
