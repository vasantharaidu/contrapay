package com.example.ui.screens

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.filled.AccountBalanceWallet
import androidx.compose.material.icons.filled.BarChart
import androidx.compose.material.icons.filled.CalendarMonth
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.CompareArrows
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.QrCodeScanner
import androidx.compose.material.icons.filled.RocketLaunch
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.example.ui.components.BadgeTone
import com.example.ui.components.SemanticStatusPill
import com.example.ui.theme.LocalContraSurfaceTokens
import kotlinx.coroutines.launch

private data class GettingStartedFeatureStep(
    val badge: String,
    val title: String,
    val subtitle: String,
    val icon: ImageVector,
    val highlights: List<String>
)

/**
 * Post-sign-in step-by-step Getting Started walkthrough.
 * Introduces ContraPay's core features one by one (swipe or Next/Back),
 * then enters the main dashboard once viewed or skipped.
 */
@Composable
fun GettingStartedOnboardingScreen(
    userDisplayName: String,
    onFinishOnboarding: () -> Unit
) {
    val tokens = LocalContraSurfaceTokens.current
    val scope = rememberCoroutineScope()
    val firstName = remember(userDisplayName) {
        userDisplayName.trim().substringBefore(" ").ifBlank { "there" }
    }

    val steps = remember(firstName) {
        listOf(
            GettingStartedFeatureStep(
                badge = "Step 1 • Cashbook & Wallets",
                title = "Welcome, $firstName!",
                subtitle = "Your private cloud ledger is ready with 4 starter wallets so you can track every rupee with paise-exact accuracy.",
                icon = Icons.Default.AccountBalanceWallet,
                highlights = listOf(
                    "4 Ready Wallets: Primary Bank, Cash, UPI Wallet & Credit Card",
                    "Log Varavu (Income) & Selavu (Expenses) in seconds with the central + button",
                    "Switch anytime between English, Tamil & Tanglish plus 10 visual themes"
                )
            ),
            GettingStartedFeatureStep(
                badge = "Step 2 • Smart Budgets & Daily",
                title = "Monthly, Weekly, Daily & Occasion Budgets",
                subtitle = "Plan recurring expenses without duplicates and monitor daily running spends with Spent & Remaining totals.",
                icon = Icons.Default.CalendarMonth,
                highlights = listOf(
                    "1-tap Repull copies last month's budget to a new month with zero duplicates",
                    "Set Occasion budgets for Marriage, Trips, Festivals, or Home Events",
                    "Daily running expenses (Newspaper, Milk, Tea) track Spent & Remaining without locking as paid"
                )
            ),
            GettingStartedFeatureStep(
                badge = "Step 3 • Bill Scan & Online Orders",
                title = "Scan Bills & Attach Receipts",
                subtitle = "Snap paper bills or UPI screenshots to auto-fill amounts, save receipt photos, and tag Online Purchases.",
                icon = Icons.Default.QrCodeScanner,
                highlights = listOf(
                    "Scan UPI QR codes or printed receipts with CameraX + on-device OCR",
                    "Attach and view full-screen receipt photos directly on any expense",
                    "Auto-detect Amazon, Flipkart, Myntra & other Online Purchases"
                )
            ),
            GettingStartedFeatureStep(
                badge = "Step 4 • Charts & Spending Insights",
                title = "Monthly, Yearly & Per-Person Charts",
                subtitle = "Spot spending trends instantly and compare who spent more or less inside your household or budget.",
                icon = Icons.Default.BarChart,
                highlights = listOf(
                    "Interactive 6-Month, 12-Month & Yearly income vs expense charts",
                    "Category Donut breakdown plus a dedicated Online Purchases summary",
                    "By-Person view showing who spent the most, least, and vs average"
                )
            ),
            GettingStartedFeatureStep(
                badge = "Step 5 • Contra Net-Off & Groups",
                title = "Settle IOUs & Split Shared Groups",
                subtitle = "Cancel mutual balances in one tap and manage trip, family, or flatmate expenses together in real time.",
                icon = Icons.Default.CompareArrows,
                highlights = listOf(
                    "One-tap Contra Net-Off settles only the exact net remainder via UPI",
                    "Safe settlement workflow: stays Awaiting Confirmation until you confirm receipt",
                    "Shared Groups with invite codes let joining members view all historical logs"
                )
            ),
            GettingStartedFeatureStep(
                badge = "Step 6 • Statements & Ready",
                title = "PDF, Excel & CSV Reports — All Ready!",
                subtitle = "Export complete statements with Opening, Running & Closing balances, and find FAQ & Feedback right inside Home.",
                icon = Icons.Default.Description,
                highlights = listOf(
                    "Reconciled Opening & Closing balances in PDF, 5-sheet Excel (.xlsx), and CSV",
                    "Searchable FAQ & in-app Feedback anytime from Home or Profile",
                    "Your ledger is synced and ready — tap below to enter ContraPay!"
                )
            )
        )
    }

    val pagerState = rememberPagerState(pageCount = { steps.size })
    val isLastPage = pagerState.currentPage == steps.lastIndex
    val progressFraction = (pagerState.currentPage + 1).toFloat() / steps.size.toFloat()

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Brush.verticalGradient(tokens.backgroundGradient))
            .windowInsetsPadding(WindowInsets.safeDrawing),
        contentAlignment = Alignment.Center
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 560.dp)
                .padding(horizontal = 20.dp, vertical = 16.dp),
            verticalArrangement = Arrangement.SpaceBetween
        ) {
            // Top bar: Getting Started header + Skip button + progress bar
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column {
                        Text(
                            text = "Getting Started",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = "Feature ${pagerState.currentPage + 1} of ${steps.size}",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    TextButton(
                        onClick = onFinishOnboarding,
                        modifier = Modifier.testTag("onboarding_skip_button")
                    ) {
                        Text(if (isLastPage) "Done" else "Skip")
                    }
                }
                LinearProgressIndicator(
                    progress = { progressFraction },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(6.dp)
                        .clip(RoundedCornerShape(999.dp))
                )
            }

            // Center Pager showing one feature step at a time
            HorizontalPager(
                state = pagerState,
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .padding(vertical = 16.dp)
            ) { pageIndex ->
                val step = steps[pageIndex]
                Box(
                    modifier = Modifier.fillMaxSize(),
                    contentAlignment = Alignment.Center
                ) {
                    Surface(
                        shape = RoundedCornerShape(tokens.cornerRadius),
                        color = tokens.cardSurface,
                        border = BorderStroke(tokens.borderWidth, tokens.cardBorder),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("onboarding_step_card_$pageIndex")
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .verticalScroll(rememberScrollState())
                                .padding(22.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(16.dp)
                        ) {
                            SemanticStatusPill(
                                label = step.badge,
                                tone = if (pageIndex == steps.lastIndex) BadgeTone.RECEIVABLE else BadgeTone.CONTRA
                            )

                            Box(
                                modifier = Modifier
                                    .size(84.dp)
                                    .clip(RoundedCornerShape(24.dp))
                                    .background(MaterialTheme.colorScheme.primaryContainer),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = step.icon,
                                    contentDescription = step.title,
                                    tint = MaterialTheme.colorScheme.onPrimaryContainer,
                                    modifier = Modifier.size(44.dp)
                                )
                            }

                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Text(
                                    text = step.title,
                                    style = MaterialTheme.typography.headlineSmall,
                                    fontWeight = FontWeight.Bold,
                                    textAlign = TextAlign.Center,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                Text(
                                    text = step.subtitle,
                                    style = MaterialTheme.typography.bodyMedium,
                                    textAlign = TextAlign.Center,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }

                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(16.dp))
                                    .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f))
                                    .padding(14.dp),
                                verticalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                step.highlights.forEach { bullet ->
                                    Row(
                                        verticalAlignment = Alignment.Top,
                                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                                    ) {
                                        Icon(
                                            imageVector = Icons.Default.CheckCircle,
                                            contentDescription = null,
                                            tint = MaterialTheme.colorScheme.primary,
                                            modifier = Modifier
                                                .padding(top = 2.dp)
                                                .size(18.dp)
                                        )
                                        Text(
                                            text = bullet,
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurface
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // Bottom Navigation: Animated Dots + Back / Next / Enter App CTA
            Column(
                verticalArrangement = Arrangement.spacedBy(14.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    repeat(steps.size) { idx ->
                        val active = idx == pagerState.currentPage
                        val dotWidth by animateDpAsState(
                            targetValue = if (active) 24.dp else 8.dp,
                            animationSpec = spring(),
                            label = "dot_w_$idx"
                        )
                        val dotColor by animateColorAsState(
                            targetValue = if (active) {
                                MaterialTheme.colorScheme.primary
                            } else {
                                MaterialTheme.colorScheme.outlineVariant
                            },
                            label = "dot_c_$idx"
                        )
                        Box(
                            modifier = Modifier
                                .height(8.dp)
                                .width(dotWidth)
                                .clip(CircleShape)
                                .background(dotColor)
                        )
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    if (pagerState.currentPage > 0) {
                        OutlinedButton(
                            onClick = {
                                scope.launch {
                                    pagerState.animateScrollToPage(pagerState.currentPage - 1)
                                }
                            },
                            shape = RoundedCornerShape(tokens.cornerRadius),
                            modifier = Modifier
                                .weight(1f)
                                .height(52.dp)
                                .testTag("onboarding_back_button")
                        ) {
                            Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Back")
                        }
                    }

                    Button(
                        onClick = {
                            if (isLastPage) {
                                onFinishOnboarding()
                            } else {
                                scope.launch {
                                    pagerState.animateScrollToPage(pagerState.currentPage + 1)
                                }
                            }
                        },
                        shape = RoundedCornerShape(tokens.cornerRadius),
                        modifier = Modifier
                            .weight(if (pagerState.currentPage > 0) 1.5f else 1f)
                            .height(52.dp)
                            .testTag(if (isLastPage) "onboarding_get_started_button" else "onboarding_next_button")
                    ) {
                        if (isLastPage) {
                            Icon(Icons.Default.RocketLaunch, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(8.dp))
                            Text("All Ready — Enter ContraPay", fontWeight = FontWeight.Bold)
                        } else {
                            Text("Next Feature", fontWeight = FontWeight.Bold)
                            Spacer(Modifier.width(6.dp))
                            Icon(Icons.AutoMirrored.Filled.ArrowForward, contentDescription = null, modifier = Modifier.size(18.dp))
                        }
                    }
                }
            }
        }
    }
}
