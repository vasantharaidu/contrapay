package com.example.ui.screens

import android.content.Intent
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.HelpOutline
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Email
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.Feedback
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.outlined.StarOutline
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.BuildConfig
import com.example.data.FeedbackCategory
import com.example.data.UserFeedback
import com.example.ui.components.BadgeTone
import com.example.ui.components.ContraCard
import com.example.ui.components.SemanticStatusPill
import com.example.ui.theme.LocalContraSurfaceTokens
import java.text.SimpleDateFormat
import java.util.Locale

private data class FaqItem(
    val id: String,
    val topic: String,
    val question: String,
    val answer: String
)

private val CONTRAPAY_FAQS = listOf(
    FaqItem(
        id = "getting_started",
        topic = "Getting Started",
        question = "How do I get started after signing in with Google?",
        answer = "Signing in automatically sets up your encrypted cloud ledger and 4 starter wallets (Primary Bank, Cash, UPI Wallet, Credit Card). From the Home screen, tap any wallet to set its opening balance, then tap '+' to record income/expenses or tap the QR/Bill scanner icon to auto-fill and attach receipts."
    ),
    FaqItem(
        id = "budgets_types",
        topic = "Budgets & Daily",
        question = "How do Monthly, Weekly, and Occasion (Marriage, Trip, Festival) budgets work?",
        answer = "In the Bills & Budgets tab, switch between Monthly, Weekly, and Occasion tabs. Monthly & Weekly budgets track spending automatically by category. Occasion budgets (e.g. Sister's Marriage, Ooty Trip, Diwali) let you tag expenses directly to the event and see exact Budget, Spent, and Remaining amounts."
    ),
    FaqItem(
        id = "daily_expenses",
        topic = "Budgets & Daily",
        question = "How do daily expenses like Newspaper or Tea work without 'Mark Paid'?",
        answer = "Choose the 'Daily' schedule when adding a recurring expense (or tap the '+ Newspaper (Daily)' quick preset). Daily items are tracked as running budgets — they never lock as 'Paid'. Tap '+ Log Daily Spend' each day to see exact Spent and Remaining amounts."
    ),
    FaqItem(
        id = "repull_duplicate",
        topic = "Budgets & Daily",
        question = "Can I repull last month's budget without creating duplicates?",
        answer = "Yes! Select the new month in Bills & Budgets and tap 'Repull <Month>'. ContraPay only copies missing categories so existing budgets are never duplicated. Importing recurring lists from Excel/CSV/Notepad is also duplicate-safe — matching titles update in place instead of creating duplicates."
    ),
    FaqItem(
        id = "scan_attach_bill",
        topic = "Bills & Charts",
        question = "How do I scan a bill or attach a receipt photo to an expense?",
        answer = "Tap the Scanner icon on Home or inside the Record Entry sheet to scan UPI QR codes or paper bills via CameraX + on-device OCR. The bill photo is automatically saved and attached! You can also tap 'Snap Bill' or 'Pick Photo' directly inside any entry, view it full-screen, or share the receipt."
    ),
    FaqItem(
        id = "online_purchases",
        topic = "Bills & Charts",
        question = "How are Online Purchases (Amazon, Flipkart, Myntra) tracked?",
        answer = "Select the 'Online Purchase' category when adding an expense — or scan an order invoice/UPI screenshot and ContraPay auto-detects Amazon, Flipkart, Myntra, Ajio, Meesho, Nykaa, and more. Charts & Trends includes a dedicated Online Purchases summary and order list."
    ),
    FaqItem(
        id = "charts_who_spent",
        topic = "Bills & Charts",
        question = "How do I view Monthly/Yearly charts and see who spent more or less?",
        answer = "Tap 'Charts & Trends' on the Home screen (or in Bills & Budgets / Profile). Switch between Trend (Monthly 6M/12M & Yearly charts), Categories & Online (Donut chart), and By Person — filter by This Month, This Year, or any specific Budget/Occasion to see who spent the most, who spent the least, and how each person compares to average."
    ),
    FaqItem(
        id = "contra_netoff",
        topic = "Groups & Sync",
        question = "What is Contra Net-Off and how do UPI settlements stay safe?",
        answer = "When two people owe each other, Contra Net-Off cancels the overlapping balance in one tap so you settle only the exact net remainder. Launching a UPI link or +91 WhatsApp nudge marks entries as 'Awaiting confirmation' — never 'Settled' — until you explicitly confirm receipt."
    ),
    FaqItem(
        id = "shared_groups",
        topic = "Groups & Sync",
        question = "Do joining members see older Shared Group expenses?",
        answer = "Yes! Every Shared Group uses an invite code vault so anyone joining or rejoining immediately sees all historical expenses and balances. Groups with 2+ members cannot be deleted (only left), and solo-archived groups preserve all logs forever if you rejoin."
    ),
    FaqItem(
        id = "excel_export",
        topic = "Bills & Charts",
        question = "How do I export a monthly Excel reconciliation report?",
        answer = "Open Profile & Studio -> Financial Statements (Excel / CSV / PDF). Choose your month (or All Time) and tap 'Export Excel (.xlsx)' for a multi-sheet styled workbook containing Executive Summary, Monthly Expenses, Wallet Reconciliation, Budgets & Recurring, and Contra Net-Off."
    ),
    FaqItem(
        id = "updates_reset",
        topic = "Getting Started",
        question = "How do App Updates and 'Clear All Data & Start Fresh' work?",
        answer = "In Profile & Studio -> App Updates & Version History, toggle Auto-check updates on launch or tap 'Check for Updates Now' to install the latest release and view full version history. To start over with a clean slate, use 'Clear All Data & Start Fresh' in Profile."
    )
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HelpFaqFeedbackScreen(
    initialTab: Int = 0,
    feedbackHistory: List<UserFeedback>,
    userEmail: String?,
    onSubmitFeedback: (category: FeedbackCategory, rating: Int, subject: String, message: String) -> Unit,
    onDeleteFeedback: (String) -> Unit,
    onShowMessage: (String) -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier
) {
    BackHandler(onBack = onBack)

    var selectedTab by remember(initialTab) { mutableIntStateOf(initialTab.coerceIn(0, 1)) }

    Scaffold(
        modifier = modifier.fillMaxSize(),
        containerColor = Color.Transparent,
        topBar = {
            TopAppBar(
                title = { Text("FAQ, Guide & Feedback") },
                navigationIcon = {
                    IconButton(
                        onClick = onBack,
                        modifier = Modifier.testTag("help_faq_back_button")
                    ) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = Color.Transparent)
            )
        }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
        ) {
            TabRow(
                selectedTabIndex = selectedTab,
                containerColor = Color.Transparent
            ) {
                Tab(
                    selected = selectedTab == 0,
                    onClick = { selectedTab = 0 },
                    text = { Text("FAQ & Guide") },
                    icon = { Icon(Icons.AutoMirrored.Filled.HelpOutline, contentDescription = null, modifier = Modifier.size(18.dp)) },
                    modifier = Modifier.testTag("faq_tab_button")
                )
                Tab(
                    selected = selectedTab == 1,
                    onClick = { selectedTab = 1 },
                    text = { Text("Feedback") },
                    icon = { Icon(Icons.Default.Feedback, contentDescription = null, modifier = Modifier.size(18.dp)) },
                    modifier = Modifier.testTag("feedback_tab_button")
                )
            }

            if (selectedTab == 0) {
                FaqAccordionTab()
            } else {
                FeedbackFormTab(
                    feedbackHistory = feedbackHistory,
                    userEmail = userEmail,
                    onSubmitFeedback = onSubmitFeedback,
                    onDeleteFeedback = onDeleteFeedback,
                    onShowMessage = onShowMessage
                )
            }
        }
    }
}

@Composable
private fun FaqAccordionTab() {
    var searchQuery by remember { mutableStateOf("") }
    var selectedTopic by remember { mutableStateOf("All") }
    var expandedId by remember { mutableStateOf<String?>(CONTRAPAY_FAQS.first().id) }

    val topics = listOf("All", "Getting Started", "Budgets & Daily", "Bills & Charts", "Groups & Sync")
    val filteredFaqs = remember(searchQuery, selectedTopic) {
        CONTRAPAY_FAQS.filter { faq ->
            val topicOk = selectedTopic == "All" || faq.topic == selectedTopic
            val q = searchQuery.trim().lowercase(Locale.US)
            val queryOk = q.isEmpty() ||
                faq.question.lowercase(Locale.US).contains(q) ||
                faq.answer.lowercase(Locale.US).contains(q) ||
                faq.topic.lowercase(Locale.US).contains(q)
            topicOk && queryOk
        }
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        item(key = "faq_search") {
            OutlinedTextField(
                value = searchQuery,
                onValueChange = { searchQuery = it },
                placeholder = { Text("Search FAQ (e.g. newspaper, bill, charts, budget)") },
                leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
                singleLine = true,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("faq_search_input")
            )
        }

        item(key = "faq_topics") {
            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                items(topics) { topic ->
                    FilterChip(
                        selected = selectedTopic == topic,
                        onClick = { selectedTopic = topic },
                        label = { Text(topic) }
                    )
                }
            }
        }

        if (filteredFaqs.isEmpty()) {
            item(key = "faq_empty") {
                ContraCard(modifier = Modifier.fillMaxWidth()) {
                    Column(modifier = Modifier.padding(18.dp)) {
                        Text("No matching FAQ found", style = MaterialTheme.typography.titleSmall)
                        Text(
                            text = "Try a different keyword or switch to the Feedback tab to ask us directly.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        } else {
            items(filteredFaqs, key = { it.id }) { faq ->
                val isExpanded = expandedId == faq.id
                ContraCard(
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("faq_card_${faq.id}"),
                    onClick = { expandedId = if (isExpanded) null else faq.id }
                ) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                SemanticStatusPill(label = faq.topic, tone = BadgeTone.NEUTRAL)
                                Spacer(Modifier.height(4.dp))
                                Text(
                                    text = faq.question,
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.SemiBold
                                )
                            }
                            Icon(
                                imageVector = if (isExpanded) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                                contentDescription = if (isExpanded) "Collapse answer" else "Expand answer",
                                tint = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        AnimatedVisibility(visible = isExpanded) {
                            Text(
                                text = faq.answer,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun FeedbackFormTab(
    feedbackHistory: List<UserFeedback>,
    userEmail: String?,
    onSubmitFeedback: (category: FeedbackCategory, rating: Int, subject: String, message: String) -> Unit,
    onDeleteFeedback: (String) -> Unit,
    onShowMessage: (String) -> Unit
) {
    val context = LocalContext.current
    val tokens = LocalContraSurfaceTokens.current
    var rating by remember { mutableIntStateOf(5) }
    var category by remember { mutableStateOf(FeedbackCategory.FEATURE) }
    var subject by remember { mutableStateOf("") }
    var message by remember { mutableStateOf("") }
    var validationError by remember { mutableStateOf<String?>(null) }

    val ratingLabel = when (rating) {
        1 -> "Needs Major Improvement"
        2 -> "Could Be Better"
        3 -> "Good"
        4 -> "Very Good"
        else -> "Love It!"
    }
    val dateFmt = remember { SimpleDateFormat("dd MMM yyyy, hh:mm a", Locale("en", "IN")) }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        item(key = "feedback_form_card") {
            ContraCard(modifier = Modifier.fillMaxWidth()) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("Share Your Feedback", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                        SemanticStatusPill(label = "v${BuildConfig.VERSION_NAME}", tone = BadgeTone.CONTRA)
                    }
                    Text(
                        text = "Tell us what you love, report a bug, or suggest new features for ContraPay.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )

                    // Interactive 5-Star Rating Row
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(
                            text = "Rate ContraPay ($rating/5 — $ratingLabel)",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                            (1..5).forEach { star ->
                                IconButton(
                                    onClick = { rating = star },
                                    modifier = Modifier
                                        .size(48.dp)
                                        .testTag("feedback_star_$star")
                                ) {
                                    Icon(
                                        imageVector = if (star <= rating) Icons.Filled.Star else Icons.Outlined.StarOutline,
                                        contentDescription = "Rate $star out of 5 stars",
                                        tint = if (star <= rating) Color(0xFFF59E0B) else MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.size(30.dp)
                                    )
                                }
                            }
                        }
                    }

                    // Category chips
                    Text("Topic", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(FeedbackCategory.entries) { cat ->
                            FilterChip(
                                selected = category == cat,
                                onClick = { category = cat },
                                label = { Text(cat.displayName) }
                            )
                        }
                    }

                    OutlinedTextField(
                        value = subject,
                        onValueChange = {
                            subject = it.take(100)
                            validationError = null
                        },
                        label = { Text("Subject") },
                        placeholder = { Text("e.g. Monthly budget chart suggestion") },
                        singleLine = true,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("feedback_subject_input")
                    )

                    OutlinedTextField(
                        value = message,
                        onValueChange = {
                            message = it.take(1000)
                            validationError = null
                        },
                        label = { Text("Your Feedback / Details") },
                        placeholder = { Text("Describe your idea, issue, or experience...") },
                        minLines = 3,
                        maxLines = 6,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("feedback_message_input")
                    )

                    if (validationError != null) {
                        Text(validationError!!, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Button(
                            onClick = {
                                when {
                                    subject.isBlank() -> validationError = "Please enter a short subject"
                                    message.isBlank() -> validationError = "Please write your feedback details"
                                    else -> {
                                        onSubmitFeedback(category, rating, subject.trim(), message.trim())
                                        subject = ""
                                        message = ""
                                    }
                                }
                            },
                            modifier = Modifier
                                .weight(1.2f)
                                .height(48.dp)
                                .testTag("submit_feedback_button")
                        ) {
                            Icon(Icons.AutoMirrored.Filled.Send, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Submit Feedback")
                        }

                        OutlinedButton(
                            onClick = {
                                val mailSubject = "ContraPay v${BuildConfig.VERSION_NAME} [${category.displayName}]: ${subject.ifBlank { "App Feedback" }}"
                                val mailBody = buildString {
                                    appendLine("Rating: $rating / 5")
                                    appendLine("Category: ${category.displayName}")
                                    appendLine("App Version: ${BuildConfig.VERSION_NAME}")
                                    if (!userEmail.isNullOrBlank()) appendLine("From: $userEmail")
                                    appendLine()
                                    appendLine(message.ifBlank { "(Write your feedback here)" })
                                }
                                val uri = Uri.parse(
                                    "mailto:vasantharaidu@gmail.com?subject=${Uri.encode(mailSubject)}&body=${Uri.encode(mailBody)}"
                                )
                                try {
                                    val intent = Intent(Intent.ACTION_SENDTO, uri).apply {
                                        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                    }
                                    context.startActivity(intent)
                                } catch (_: Exception) {
                                    onShowMessage("No email app found — feedback is safely saved in your account")
                                }
                            },
                            modifier = Modifier
                                .weight(0.9f)
                                .height(48.dp)
                                .testTag("email_feedback_button")
                        ) {
                            Icon(Icons.Default.Email, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Email", maxLines = 1)
                        }
                    }
                }
            }
        }

        if (feedbackHistory.isNotEmpty()) {
            item(key = "feedback_history_header") {
                Text(
                    text = "Your Submitted Feedback (${feedbackHistory.size})",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold
                )
            }
            items(feedbackHistory, key = { it.id }) { fb ->
                Surface(
                    shape = RoundedCornerShape(tokens.cornerRadius),
                    color = tokens.cardSurface,
                    border = BorderStroke(tokens.borderWidth, tokens.cardBorder),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                SemanticStatusPill(label = fb.categoryEnum.displayName, tone = BadgeTone.CONTRA)
                                SemanticStatusPill(label = "${fb.rating} ★", tone = BadgeTone.RECEIVABLE)
                            }
                            IconButton(
                                onClick = { onDeleteFeedback(fb.id) },
                                modifier = Modifier.size(40.dp)
                            ) {
                                Icon(
                                    Icons.Default.Delete,
                                    contentDescription = "Delete feedback entry",
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }
                        Text(fb.subject, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                        Text(fb.message, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        val ts = fb.createdAt?.toDate()?.let { dateFmt.format(it) } ?: "Just now"
                        Text(
                            text = "Submitted $ts • v${fb.appVersion}",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        }
    }
}
