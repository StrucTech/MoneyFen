package com.moneyfen.app.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.moneyfen.app.Notifier
import com.moneyfen.app.app
import com.moneyfen.app.data.AccountType
import com.moneyfen.app.data.CategoryType
import com.moneyfen.app.data.GAP
import com.moneyfen.app.data.GoalEntity
import com.moneyfen.app.data.REIMBURSED
import com.moneyfen.app.data.Repository
import com.moneyfen.app.data.Snapshot
import com.moneyfen.app.data.TxEntity
import com.moneyfen.app.data.kindOf
import com.moneyfen.core.AutoAction
import com.moneyfen.core.TxKind
import kotlinx.coroutines.launch

/** Every transaction that needs a word from the user, one card after another. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DecideScreen(snap: Snapshot) {
    val nav = LocalNav.current
    val review = snap.toReview.sortedByDescending { it.time }
    Column(Modifier.fillMaxSize()) {
        TopAppBar(
            windowInsets = WindowInsets(0, 0, 0, 0),
            title = {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(tr("Needs your decision (${review.size})", "محتاج قرارك (${review.size})"))
                    InfoTip("decide", title = tr("Needs your decision", "محتاج قرارك"))
                }
            },
            navigationIcon = { IconButton(onClick = { nav.popBackStack() }) { Icon(Icons.AutoMirrored.Filled.ArrowBack, null) } },
        )
        if (review.isEmpty()) Text(tr("Nothing waiting — all good 👌", "مفيش حاجة مستنية — كله تمام 👌"), Modifier.padding(24.dp))
        LazyColumn(Modifier.fillMaxSize()) {
            items(review, key = { it.id }) { t -> SectionCard { DecideItem(t, snap) } }
        }
    }
}

private enum class Step { CHOOSE, CATEGORY, LENT, MOVE, SAVE }

/** Which way the money moved between me and a person; the maths is the same running balance. */
private enum class PersonAsk { LEND, PAY_BACK, REPAID, BORROW }

/** One decision: what the transaction is, big buttons, and "always do this with <name>". */
@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
fun DecideItem(t: TxEntity, snap: Snapshot) {
    val repo = LocalRepo.current
    val ctx = LocalContext.current
    val incoming = kindOf(t).direction > 0
    val isIncome = snap.categoryOf(t)?.categoryType == CategoryType.INCOME
    var step by remember(t.id) { mutableStateOf(if (incoming && isIncome) Step.SAVE else Step.CHOOSE) }
    var always by remember(t.id) { mutableStateOf(false) }
    var split by remember(t.id) { mutableStateOf(false) }
    var details by remember(t.id) { mutableStateOf(false) }
    var ask by remember(t.id) { mutableStateOf(if (incoming) PersonAsk.REPAID else PersonAsk.LEND) }
    val party = t.party?.trim().orEmpty()
    val kind = kindOf(t)
    val onCard = kind.isCreditCardKind

    fun decide(action: AutoAction, accountId: Long? = null, newName: String? = null, categoryId: Long? = null, goal: Repository.GoalPart? = null) {
        ctx.app.appScope.launch {
            repo.decide(t.id, action, always, accountId, newName, categoryId, goal)
            if (action != AutoAction.INCOME) Notifier.cancel(ctx, t.id)
        }
    }

    // What it is
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(party.ifBlank { if (t.note == GAP) tr("Bank difference", "فرق البنك") else kindLabel(kind) }, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
        Text((if (incoming) "+" else "−") + money(t.amount) + if (t.currency != "EGP") " ${t.currency}" else "",
            style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, color = amountColor(if (incoming) 1.0 else -1.0))
    }
    Text((snap.accountById[t.accountId]?.account?.name ?: "") + " · " + dateFmt(t.time, "dd MMM HH:mm"),
        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)

    Column(Modifier.padding(top = 8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        when (step) {
            Step.CHOOSE -> {
                if (!incoming) {
                    ChoiceButton("🙋 " + tr("Spent for me", "صرف ليا"), "forMe") {
                        if (kind == TxKind.TRANSFER_OUT || kind == TxKind.MANUAL_OUT) step = Step.CATEGORY else decide(AutoAction.MINE)
                    }
                    ChoiceButton("🤝 " + tr("Lent to someone / they'll pay me back", "سلّفت حد / لحد هيرجعهولي"), "forSomeone") { ask = PersonAsk.LEND; step = Step.LENT }
                    if (!onCard) ChoiceButton("💸 " + tr("Paying back money I borrowed", "بسدد سلفة عليا"), "payBack") { ask = PersonAsk.PAY_BACK; step = Step.LENT }
                    ChoiceButton("🔁 " + tr("To another account of mine", "لحساب تاني ليا"), "betweenMine") { step = Step.MOVE }
                    ChoiceButton("✂️ " + tr("Split…", "تقسيم…"), null, primary = false) { split = true }
                } else {
                    ChoiceButton("💰 " + tr("Income", "دخل"), "income") { step = Step.SAVE }
                    ChoiceButton("🤝 " + tr("Someone is paying me back", "حد بيسدد لي"), "repayment") { ask = PersonAsk.REPAID; step = Step.LENT }
                    ChoiceButton("🙏 " + tr("I borrowed it from someone", "استلفتهم من حد"), "borrowed") { ask = PersonAsk.BORROW; step = Step.LENT }
                    ChoiceButton("🔁 " + tr("From another account of mine", "من حساب تاني ليا"), "betweenMine") { step = Step.MOVE }
                    ChoiceButton("📥 " + tr("Not income", "مش دخل"), "notIncome") { decide(AutoAction.NOT_INCOME) }
                }
            }
            Step.CATEGORY -> {
                Text(tr("What was it for?", "كان على إيه؟"), fontWeight = FontWeight.SemiBold)
                androidx.compose.foundation.layout.FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    snap.categories.filter { it.categoryType == CategoryType.EXPENSE }.sortedBy { it.sortOrder }.forEach { c ->
                        AssistChip(onClick = { decide(AutoAction.MINE, categoryId = c.id) }, label = { Text("${c.emoji} " + if (isAr()) c.nameAr else c.nameEn) })
                    }
                }
                TextButton(onClick = { step = Step.CHOOSE }) { Text(tr("Back", "رجوع")) }
            }
            Step.MOVE -> MoveStep(t, snap, onBack = { step = Step.CHOOSE }) { accountId, goal -> decide(AutoAction.INTERNAL, accountId, goal = goal) }
            Step.LENT -> {
                val lents = snap.owedToMe.map { it.account }
                val word = party.split(' ').firstOrNull { it.length >= 3 }
                var lentId by remember(t.id) {
                    mutableStateOf(lents.firstOrNull { word != null && it.name.contains(word, true) }?.id
                        ?: repo.prefs.lastLent.takeIf { id -> lents.any { it.id == id } } ?: lents.firstOrNull()?.id)
                }
                var newLent by remember(t.id) { mutableStateOf(if (lents.isEmpty()) party else "") }
                LentPicker(lents, lentId, { lentId = it }, newLent, { newLent = it }, label = when (ask) {
                    PersonAsk.LEND -> tr("Who will pay you back", "مين هيرجعلك الفلوس")
                    PersonAsk.PAY_BACK -> tr("Who are you paying back", "بتسدد لمين")
                    PersonAsk.REPAID -> tr("Who is paying you back", "مين اللي بيسدد")
                    PersonAsk.BORROW -> tr("Who did you borrow from", "استلفت من مين")
                })
                val before = if (newLent.isBlank()) lentId?.let { snap.accountById[it]?.balanceEgp } ?: 0.0 else 0.0
                val after = before + snap.toEgp(t.amount, t.currency) * (if (incoming) -1 else 1)
                Text(tr("After this: ", "بعد كده: ") + personBalance(after), color = amountColor(after), fontWeight = FontWeight.SemiBold)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(enabled = lentId != null || newLent.isNotBlank(), onClick = { decide(AutoAction.REPAID, if (newLent.isBlank()) lentId else null, newLent.ifBlank { null }) }) { Text(tr("Done", "تمام")) }
                    TextButton(onClick = { step = Step.CHOOSE }) { Text(tr("Back", "رجوع")) }
                }
            }
            Step.SAVE -> SaveStep(t, snap, alreadyIncome = isIncome, always = { always },
                onBack = if (incoming) ({ step = Step.CHOOSE }) else null, onDetails = { details = true })
        }

        // Already income (salary, a known source): only the saving is asked, nothing to remember
        if (party.isNotBlank() && !(step == Step.SAVE && isIncome)) {
            Row(Modifier.fillMaxWidth().clickable { always = !always }, verticalAlignment = Alignment.CenterVertically) {
                Checkbox(always, { always = it })
                Text(tr("Always do this with ", "اعمل كده دايماً مع ") + party, Modifier.weight(1f, fill = false), style = MaterialTheme.typography.bodyMedium)
                InfoTip("alwaysThis", title = tr("Always do this", "اعمل كده دايماً"))
            }
        }
    }
    if (split) ReviewDialog(t) { split = false }
    if (details) SaveDialog(t, snap) { details = false }
}

/** Which of my accounts is on the other side, and whether the money is for a goal. */
@Composable
private fun MoveStep(t: TxEntity, snap: Snapshot, onBack: () -> Unit, onDone: (Long?, Repository.GoalPart?) -> Unit) {
    val nav = LocalNav.current
    val out = kindOf(t).direction < 0
    val people = setOf(AccountType.LENT, AccountType.BORROWED)
    val others = snap.accounts.map { it.account }.filter {
        !it.archived && !it.isHolding && it.id != t.accountId && it.accountType !in people && (out || !it.accountType.liability)
    }
    // null = not picked yet, 0 = an account that isn't in the app
    var picked by remember(t.id) { mutableStateOf<Long?>(null) }
    Picker(if (out) tr("To which account?", "لأنهي حساب؟") else tr("From which account?", "من أنهي حساب؟"), others.map { it.id } + 0L, picked,
        { id -> others.firstOrNull { it.id == id }?.let { "${it.accountType.emoji} ${it.name}" } ?: tr("— not in the app —", "— مش موجود في التطبيق —") }, { picked = it })
    if (picked == 0L) {
        Text(tr("The app won't see this money any more. Better add the account first, then come back.",
            "التطبيق مش هيبقى شايف الفلوس دي. الأحسن تضيف الحساب الأول وترجع."), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
        TextButton(onClick = { nav.navigate("account/0") }) { Text(tr("+ Add the account", "+ ضيف الحساب")) }
    }
    val other = others.firstOrNull { it.id == picked }
    val goals = snap.goals.filter { !it.wholeAccount }
    var goalId by remember(t.id) { mutableStateOf<Long?>(null) }
    val goal = goals.firstOrNull { it.id == goalId }
    val askGoal = other != null && !other.accountType.liability && goals.isNotEmpty() && snap.accountById[t.accountId]?.account?.accountType?.liability == false
    val from = if (out) t.accountId else picked
    val reservedThere = goal?.let { g -> snap.goalSplit(g).filter { it.first == from }.sumOf { it.second } } ?: 0.0
    var alreadySaved by remember(t.id, goalId, picked) { mutableStateOf(reservedThere >= snap.toEgp(t.amount, t.currency) - 0.5) }
    if (askGoal) {
        Picker(tr("Is it for a goal?", "تبع أنهي هدف؟"), listOf<GoalEntity?>(null) + goals, goal,
            { g -> g?.let { "${it.emoji} ${it.name}" } ?: tr("— no goal —", "— مش تبع هدف —") }, { goalId = it?.id })
        if (goal != null && reservedThere > 0.5) SwitchRow(tr("It was already saved for this goal", "كانت محجوزة للهدف ده من قبل"),
            if (alreadySaved) tr("Only its place changes; the goal's total stays the same", "مكانها بس اللي هيتغير، وإجمالي الهدف زي ما هو")
            else tr("New savings: the goal's total goes up", "تحويش جديد: إجمالي الهدف هيزيد"), alreadySaved) { alreadySaved = it }
        else if (goal != null) Text(tr("New savings: the goal's total goes up", "تحويش جديد: إجمالي الهدف هيزيد"), style = MaterialTheme.typography.bodySmall)
    }
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Button(enabled = picked != null, onClick = {
            onDone(other?.id, if (askGoal && goal != null) Repository.GoalPart(goal.id, isNew = !(alreadySaved && reservedThere > 0.5)) else null)
        }) { Text(tr("Done", "تمام")) }
        TextButton(onClick = onBack) { Text(tr("Back", "رجوع")) }
    }
}

@Composable
private fun ChoiceButton(label: String, help: String?, primary: Boolean = true, onClick: () -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        if (primary) Button(onClick = onClick, modifier = Modifier.weight(1f)) { Text(label) }
        else OutlinedButton(onClick = onClick, modifier = Modifier.weight(1f)) { Text(label) }
        InfoTip(help, title = label)
    }
}

/** Income: how much to save from it, in the same card. */
@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
private fun SaveStep(t: TxEntity, snap: Snapshot, alreadyIncome: Boolean, always: () -> Boolean, onBack: (() -> Unit)?, onDetails: () -> Unit) {
    val repo = LocalRepo.current
    val ctx = LocalContext.current
    val total = snap.toEgp(t.amount, t.currency)
    var amount by remember(t.id) { mutableStateOf("") }
    var suggested by remember(t.id) { mutableStateOf<Double?>(null) }
    LaunchedEffect(t.id) {
        val s = repo.suggestedSave(t)
        suggested = s
        if (amount.isEmpty()) amount = fmtPlain(Math.round(s * 100) / 100.0)
    }
    val pots = snap.goals
    var goalId by remember(t.id) { mutableStateOf(repo.prefs.lastSaveGoal.takeIf { id -> pots.any { it.id == id } }) }
    val repaid = snap.txs.any { it.linkedTxId == t.id && it.note == REIMBURSED }

    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(tr("How much do you want to save from it?", "هتحوش كام منهم؟"), Modifier.weight(1f, fill = false))
        InfoTip("savePercent")
    }
    NumberField(tr("Amount to save", "المبلغ اللي هيتحوش"), amount, { amount = it })
    androidx.compose.foundation.layout.FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        suggested?.let { sg -> AssistChip(onClick = { amount = fmtPlain(Math.round(sg * 100) / 100.0) }, label = { Text(tr("Suggested ", "المقترح ") + fmt0(sg)) }) }
        AssistChip(onClick = { amount = fmtPlain(total) }, label = { Text(tr("All", "الكل")) })
        AssistChip(onClick = { amount = "0" }, label = { Text(tr("Nothing", "ولا حاجة")) })
    }
    Picker(tr("Put it in", "حطه في"), listOf<GoalEntity?>(null) + pots, pots.firstOrNull { it.id == goalId },
        { g -> g?.let { "${it.emoji} ${it.name}" } ?: tr("🐷 Savings pot (auto)", "🐷 التحويش (تلقائي)") }, { goalId = it?.id })
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
        Button(onClick = {
            val v = (parseNum(amount) ?: 0.0).coerceIn(0.0, total)
            val alw = always()
            ctx.app.appScope.launch {
                if (!alreadyIncome || alw) repo.decide(t.id, AutoAction.INCOME, alw)
                repo.saveFromIncome(t.id, v, goalId)
                Notifier.cancel(ctx, t.id)
            }
        }) { Text(tr("Save", "حفظ")) }
        // Partial repayment and the other details of the old dialog
        if (!repaid) TextButton(onClick = onDetails) { Text(tr("More…", "تفاصيل…")) }
        if (onBack != null) TextButton(onClick = onBack) { Text(tr("Not income?", "مش دخل؟")) }
    }
}

/** Short label of an "always" action, for the rules screen. */
@Composable
fun autoActionLabel(a: AutoAction): String = when (a) {
    AutoAction.MINE -> tr("spent for me", "صرف ليا")
    AutoAction.REPAID -> tr("lent / borrowed", "سلف مع شخص")
    AutoAction.INTERNAL -> tr("between my accounts", "بين حساباتي")
    AutoAction.INCOME -> tr("income", "دخل")
    AutoAction.NOT_INCOME -> tr("not income", "مش دخل")
}
