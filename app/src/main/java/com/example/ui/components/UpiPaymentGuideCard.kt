package com.example.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.Info
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import com.example.R

/**
 * Compact, expandable instruction banner explaining NPCI/PSP third-party UPI
 * link restrictions and the reliable alternatives inside ContraPay.
 */
@Composable
fun UpiPaymentGuideCard(
    modifier: Modifier = Modifier,
    isMerchantQr: Boolean = false,
    initiallyExpanded: Boolean = isMerchantQr,
    testTag: String = "upi_payment_guide_card"
) {
    var expanded by remember(initiallyExpanded) { mutableStateOf(initiallyExpanded) }
    val titleRes = if (isMerchantQr) {
        R.string.upi_guide_title_merchant
    } else {
        R.string.upi_guide_title
    }

    Surface(
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.65f),
        modifier = modifier
            .fillMaxWidth()
            .testTag(testTag)
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp)
                    .clickable(role = Role.Button) { expanded = !expanded }
                    .padding(horizontal = 12.dp, vertical = 10.dp)
                    .testTag("${testTag}_toggle"),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(
                    imageVector = Icons.Default.Info,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSecondaryContainer,
                    modifier = Modifier.size(18.dp)
                )
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = stringResource(titleRes),
                        style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                        color = MaterialTheme.colorScheme.onSecondaryContainer
                    )
                    if (!expanded) {
                        Text(
                            text = stringResource(R.string.upi_guide_subtitle_collapsed),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSecondaryContainer.copy(alpha = 0.82f)
                        )
                    }
                }
                Icon(
                    imageVector = if (expanded) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                    contentDescription = if (expanded) "Hide UPI instructions" else "Show UPI instructions",
                    tint = MaterialTheme.colorScheme.onSecondaryContainer,
                    modifier = Modifier.size(20.dp)
                )
            }

            AnimatedVisibility(visible = expanded) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 12.dp, end = 12.dp, bottom = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    GuideBullet(
                        label = stringResource(R.string.upi_guide_why_label),
                        body = stringResource(R.string.upi_guide_why_body)
                    )
                    GuideBullet(
                        label = stringResource(R.string.upi_guide_merchant_label),
                        body = stringResource(R.string.upi_guide_merchant_body)
                    )
                    GuideBullet(
                        label = stringResource(R.string.upi_guide_personal_label),
                        body = stringResource(R.string.upi_guide_personal_body)
                    )
                    Spacer(Modifier.height(0.dp))
                }
            }
        }
    }
}

@Composable
private fun GuideBullet(
    label: String,
    body: String
) {
    val contentColor = MaterialTheme.colorScheme.onSecondaryContainer
    val text = buildAnnotatedString {
        withStyle(SpanStyle(fontWeight = FontWeight.SemiBold)) {
            append("• $label ")
        }
        append(body)
    }
    Text(
        text = text,
        style = MaterialTheme.typography.bodySmall,
        color = contentColor.copy(alpha = 0.92f)
    )
}
