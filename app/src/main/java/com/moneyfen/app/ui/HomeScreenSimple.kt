package com.moneyfen.app.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.moneyfen.app.app
import com.moneyfen.app.data.AccountType
import com.moneyfen.app.data.AccountView
import com.moneyfen.app.data.Prices
import com.moneyfen.app.data.Snapshot
import com.moneyfen.app.data.monthRange
import kotlinx.coroutines.launch
import kotlin.math.abs

/**
 * Simple home (prefs.simpleUi on): one big number first, details folded away.
 * Top to bottom: needs your decision · bank difference · you can spend today · you can spend · my accounts · people ·
 * net worth (folded) · one line of prices. Everything the old [HomeScreen] shows is still here, further down or folded.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HomeScreenSimple(snap: Snapshot) {
    val repo = LocalRepo.current
    val nav = LocalNav.current
    val hide = LocalHide.current

    Column(Modifier.fillMaxSize()) {
        TopAppBar(
            windowInsets = WindowInsets(0, 0, 0, 0),
            title = { Text("MoneyFen") },
            actions = {
                IconButton(onClick = { repo.prefs.hideAmounts = !hide }) {
                    Icon(if (hide) Icons.Default.VisibilityOff else Icons.Default.Visibility, tr("Hide amounts", "اخفي المبالغ"))
                }
            },
        )
        LazyColumn(Modifier.fillMaxSize()) {
            if (snap.toReview.isNotEmpty()) item(key = "decide") { DecideCard(snap) }

            item(key = "gap") { GapCard(snap) }

            if (snap.accounts.isEmpty()) item(key = "empty") {
                SectionCard(tr("No accounts yet", "لسه مفيش حسابات")) {
                    Text(tr("Import your bank SMS from Settings, or add an account manually.", "استورد رسايل البنك من الإعدادات، أو ضيف حساب بإيدك."))
                }
            } else {
                item(key = "today") { TodayCard(snap) }
                item(key = "canSpend") {
                    CollapsibleCard(tr("You can spend", "معاك تصرف"), key = "canSpendOpen", help = "canSpend", defaultCollapsed = false) { SafeDetails(snap) }
                }
                item(key = "accounts") { AccountsCard(snap) }
                item(key = "people") { PeopleCard(snap) }
                item(key = "netWorth") {
                    CollapsibleCard(tr("Net worth", "صافي الثروة"), key = "netWorth", help = "netWorth") {
                        Text(money(snap.netWorth, currency = "EGP"), style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold, color = amountColor(snap.netWorth))
                        Spacer(Modifier.height(6.dp))
                        LabelValue(tr("Assets", "الأصول"), money(snap.assets), amountColor(1.0))
                        LabelValue(tr("Debts", "الديون"), money(snap.liabilities), amountColor(-1.0))
                        NetWorthToggles(snap)
                    }
                }
            }

            item(key = "prices") { PricesLine(snap.accounts.any { it.account.isHolding }) }

            val dues = snap.statements.groupBy { it.accountId }.mapNotNull { (_, l) -> l.maxByOrNull { it.time } }
                .filter { System.currentTimeMillis() - it.time < 40L * 86_400_000 }
            if (dues.isNotEmpty()) item(key = "dues") {
                SectionCard(tr("Credit card statements", "كشوف البطاقة")) {
                    dues.forEach { s ->
                        val acc = snap.accountById[s.accountId]?.account?.name ?: ""
                        Text("💳 $acc: ${money(s.amount)} — " + tr("min", "الحد الأدنى") + " ${money(s.minDue ?: 0.0)} " + tr("before", "قبل") + " ${s.dueDate ?: ""}")
                    }
                }
            }

            item(key = "month") { MonthCard(snap) }

            item(key = "add") {
                Row(Modifier.fillMaxWidth().padding(12.dp), horizontalArrangement = Arrangement.Center) {
                    FilledTonalButton(onClick = { nav.navigate("account/0") }) {
                        Icon(Icons.Default.Add, null); Text(tr(" Add account / asset / debt", " ضيف حساب / أصل / دين"))
                    }
                }
            }
        }
    }
}

/** "Needs your decision (n)": the newest one right here, the rest on the decide screen. */
@Composable
private fun DecideCard(snap: Snapshot) {
    val nav = LocalNav.current
    val review = snap.toReview.sortedByDescending { it.time }
    val first = review.firstOrNull() ?: return
    SectionCard(tr("Needs your decision (${review.size})", "محتاج قرارك (${review.size})"), help = "decide", action = {
        if (review.size > 1) TextButton(onClick = { nav.navigate("decide") }) { Text(tr("All", "الكل")) }
    }) {
        key(first.id) { DecideItem(first, snap) }
    }
}

/** The one big number: what you can spend today, with one line about the days after. */
@Composable
private fun TodayCard(snap: Snapshot) {
    val d = snap.daily()
    SectionCard {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(tr("You can spend today", "تقدر تصرف النهارده"), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
            InfoTip("today", title = tr("You can spend today", "تقدر تصرف النهارده"))
        }
        Text(money(maxOf(0.0, d.allowance), decimals = false, currency = "EGP"), style = MaterialTheme.typography.displaySmall,
            fontWeight = FontWeight.Bold, color = amountColor(d.allowance))
        if (d.allowance > 0) ProgressLine((d.regularToday / d.allowance).toFloat(), over = d.regularToday > d.allowance)
        val parts = buildList {
            if (d.daysLeft > 1) add(tr("From tomorrow ", "من بكره ") + money(maxOf(0.0, d.fromTomorrow), decimals = false) + tr("/day", "/يوم"))
            add(tr("Until salary ", "لحد المرتب ") + money(d.safeNow, decimals = false))
            add(tr("${d.daysLeft} days", "${d.daysLeft} يوم"))
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(parts.joinToString(" · "), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.weight(1f, fill = false))
            if (d.daysLeft > 1) InfoTip("fromTomorrow", title = tr("From tomorrow", "من بكره"))
        }
    }
}

/** A bank difference with no explanation yet: "where did it go?" */
@Composable
private fun GapCard(snap: Snapshot) {
    val repo = LocalRepo.current
    val nav = LocalNav.current
    val ctx = LocalContext.current
    val ignored = repo.prefs.gapIgnored
    val g = remember(snap, ignored) { snap.openGaps(ignored) }.firstOrNull() ?: return
    val out = g.amount < 0
    SectionCard(tr("⚠️ Bank difference", "⚠️ فرق البنك"), help = "gap") {
        Text(if (out) tr("${money(-g.amount)} left ${g.account.name} without a message. Where did it go?", "${money(-g.amount)} خرجوا من ${g.account.name} من غير رسالة. راحوا فين؟")
            else tr("${money(g.amount)} came into ${g.account.name} without a message. Where from?", "${money(g.amount)} دخلوا ${g.account.name} من غير رسالة. جم منين؟"))
        Text(dateFmt(g.tx.time, "dd MMM HH:mm"), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(onClick = { ctx.app.appScope.launch { repo.explainGap(g) }; nav.navigate("decide") }) { Text(tr("Answer", "جاوب")) }
            TextButton(onClick = { repo.prefs.gapIgnored = ignored + g.tx.id }) { Text(tr("Ignore", "تجاهل")) }
        }
    }
}

/** Real balance of every account, and under it what goals hold and what's left. Tap opens the account. */
@Composable
private fun AccountsCard(snap: Snapshot) {
    val nav = LocalNav.current
    val list = snap.accounts.filter { !it.account.archived && !isPerson(it) }.sortedBy { it.account.accountType.ordinal }
    if (list.isEmpty()) return
    SectionCard(tr("My accounts", "حساباتي")) {
        list.forEach { av ->
            val a = av.account
            Column(Modifier.fillMaxWidth().clickable { nav.navigate(if (a.isHolding) "account/${a.id}" else "history/${a.id}") }.padding(vertical = 8.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(a.accountType.emoji + "  " + a.name, Modifier.weight(1f), maxLines = 1)
                    val debt = a.accountType.liability && av.balanceEgp < -0.5
                    Text((if (debt) tr("you owe ", "عليك ") else "") + money(if (debt) -av.balanceEgp else av.balanceEgp, decimals = false),
                        color = amountColor(av.balanceEgp), fontWeight = FontWeight.Medium)
                }
                if (snap.reserved(a.id) > 0.5) {
                    val free = snap.toEgp(av.balance, a.currency) - snap.reserved(a.id)
                    val goals = snap.goals.mapNotNull { g ->
                        val part = snap.goalSplit(g).filter { it.first == a.id }.sumOf { it.second }
                        if (part > 0.5) "${g.emoji} ${g.name} " + money(part, decimals = false) else null
                    }.joinToString(" · ")
                    Text(goals + if (free < -0.5) "" else tr(" · free ", " · متاح ") + money(free, decimals = false),
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    if (free < -0.5) Text(tr("⚠️ Goals are more than the balance by ", "⚠️ الأهداف أكتر من الرصيد بـ ") + money(-free, decimals = false),
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
                }
            }
        }
    }
}

private fun isPerson(av: AccountView) = av.account.accountType == AccountType.LENT || av.account.accountType == AccountType.BORROWED

/** One balance per person: who owes whom. Settled people stay behind one line. */
@Composable
private fun PeopleCard(snap: Snapshot) {
    val nav = LocalNav.current
    val people = snap.accounts.filter { !it.account.archived && isPerson(it) }
    if (people.isEmpty()) return
    val (settled, active) = people.partition { abs(it.balanceEgp) <= 0.5 }
    var showSettled by remember { mutableStateOf(false) }
    SectionCard(tr("Lent / borrowed", "السلف"), help = "borrowed") {
        (active.sortedByDescending { abs(it.balanceEgp) } + if (showSettled) settled else emptyList()).forEach { av ->
            Row(Modifier.fillMaxWidth().clickable { nav.navigate("history/${av.account.id}") }.padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("🤝  " + av.account.name, Modifier.weight(1f), maxLines = 1)
                Text(personBalance(av.balanceEgp), color = amountColor(if (abs(av.balanceEgp) <= 0.5) 0.0 else av.balanceEgp), fontWeight = FontWeight.Medium)
            }
        }
        if (settled.isNotEmpty()) TextButton(onClick = { showSettled = !showSettled }) {
            Text(if (showSettled) tr("Hide settled", "اخفي الخالصين") else tr("Settled (${settled.size})", "خالصين (${settled.size})"))
        }
    }
}

/** One small line (gold 21 · USD · last update); tap opens the full prices card. Refreshes when older than an hour. */
@Composable
private fun PricesLine(hasHoldings: Boolean) {
    val repo = LocalRepo.current
    val prefs = repo.prefs
    var open by remember { mutableStateOf(!prefs.isCollapsed("prices")) }
    if (open) {
        PricesCard(hasHoldings)
        TextButton(onClick = { open = false; prefs.setCollapsed("prices", true) }, modifier = Modifier.padding(horizontal = 12.dp)) {
            Text(tr("Hide prices", "اقفل الأسعار"))
        }
        return
    }
    LaunchedEffect(Unit) {
        if (System.currentTimeMillis() - prefs.pricesAt > 60 * 60_000L && (hasHoldings || prefs.autoUsd)) Prices.refreshAll(repo)
    }
    val parts = buildList {
        if (prefs.gold24Gram > 0) add(tr("Gold 21k ", "دهب ٢١ ") + fmt0(prefs.goldGram(21)))
        add(tr("USD ", "دولار ") + fmt(prefs.usdRate))
        if (prefs.pricesAt > 0) add(dateFmt(prefs.pricesAt, "dd MMM HH:mm"))
    }
    Text(
        "📈 " + parts.joinToString(" · "),
        style = MaterialTheme.typography.bodySmall,
        color = if (prefs.pricesError.isNotBlank()) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.fillMaxWidth().clickable { open = true; prefs.setCollapsed("prices", false) }.padding(horizontal = 24.dp, vertical = 12.dp),
    )
}

/** "This month" from the old home, folded. */
@Composable
private fun MonthCard(snap: Snapshot) {
    val (from, to) = monthRange()
    val month = snap.totals(from, to)
    val pct = LocalRepo.current.prefs.savingsPercent
    CollapsibleCard(tr("This month", "الشهر ده") + " · " + periodLabel(from, to), key = "month", help = "salaryDay") {
        LabelValue(tr("Income", "الدخل"), money(month.income), amountColor(1.0))
        LabelValue(tr("Spent", "المصروف"), money(month.expense), amountColor(-1.0))
        LabelValue(tr("Saved", "اتحوش"), money(month.saved), amountColor(month.saved))
        if (month.income > 0) {
            val target = month.income * pct / 100
            Spacer(Modifier.height(6.dp))
            Text(tr("Savings goal $pct% = ", "هدف الادخار $pct% = ") + money(target), style = MaterialTheme.typography.bodySmall)
            ProgressLine((month.saved / target).toFloat(), over = month.saved < 0)
        }
    }
}
