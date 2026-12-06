package com.anasjumabay.lokey.ui.screens.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Storage
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.anasjumabay.lokey.domain.PlanPeriodKind
import com.anasjumabay.lokey.domain.PlanSubscription
import com.anasjumabay.lokey.domain.StoragePlan
import com.anasjumabay.lokey.domain.SubscriptionState
import com.anasjumabay.lokey.domain.VaultError
import com.anasjumabay.lokey.ui.components.LkFormat
import com.anasjumabay.lokey.ui.components.LkTopBar
import com.anasjumabay.lokey.ui.components.PrimaryButton
import com.anasjumabay.lokey.ui.components.SecondaryButton
import com.anasjumabay.lokey.ui.components.lkCard
import com.anasjumabay.lokey.ui.components.lkScreen
import com.anasjumabay.lokey.ui.nav.LocalAppStore
import com.anasjumabay.lokey.ui.nav.LocalRepository
import com.anasjumabay.lokey.ui.nav.LocalRouter
import com.anasjumabay.lokey.ui.theme.LocalHaptics
import com.anasjumabay.lokey.ui.theme.LocalLk
import com.anasjumabay.lokey.ui.theme.lkFont
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import java.text.DateFormat
import java.text.NumberFormat
import java.util.Currency
import java.util.Date
import java.util.Locale

private val ru = Locale("ru", "RU")

/** Хранилище и тариф (iOS PlansView). Оплата — через магазин приложений позже; сейчас серверное подтверждение без транзакции. */
@Composable
fun PlansScreen() {
    val c = LocalLk.current
    val store = LocalAppStore.current
    val repo = LocalRepository.current
    val router = LocalRouter.current
    val haptics = LocalHaptics.current
    val scope = rememberCoroutineScope()
    val storage by store.storage.collectAsState()

    var plans by remember { mutableStateOf<List<StoragePlan>>(emptyList()) }
    var sub by remember { mutableStateOf<PlanSubscription?>(null) }
    var loading by remember { mutableStateOf(true) }
    var loadError by remember { mutableStateOf<String?>(null) }
    var busyID by remember { mutableStateOf<String?>(null) }
    var confirmCancel by remember { mutableStateOf(false) }

    fun load() {
        loading = true; loadError = null
        scope.launch {
            try {
                plans = repo.plans(); sub = repo.subscription()
                store.refreshCases()
            } catch (e: CancellationException) { throw e }
            catch (e: Exception) { loadError = (e as? VaultError)?.message ?: "Не удалось загрузить тарифы" }
            finally { loading = false }
        }
    }
    LaunchedEffect(Unit) { load() }

    Column(Modifier.lkScreen().statusBarsPadding()) {
        LkTopBar(Modifier.padding(horizontal = 20.dp).padding(top = 8.dp), title = "Хранилище и тариф", onBack = { router.pop() })
        if (loading && plans.isEmpty()) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator(color = c.accent) }
        } else if (loadError != null && plans.isEmpty()) {
            Column(Modifier.fillMaxSize().padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(14.dp, Alignment.CenterVertically)) {
                Icon(Icons.Rounded.Warning, null, Modifier.size(34.dp), tint = c.warn)
                Text(loadError!!, style = lkFont(15, FontWeight.Medium), color = c.text2, textAlign = TextAlign.Center)
                SecondaryButton("Повторить", { load() }, Modifier.padding(horizontal = 60.dp))
            }
        } else {
            Column(
                Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp).padding(top = 12.dp, bottom = 40.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                // Занято
                Column(Modifier.fillMaxWidth().lkCard(22.dp).padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("СЕЙЧАС ЗАНЯТО", style = lkFont(11, FontWeight.ExtraBold).copy(letterSpacing = 0.8.sp), color = c.muted)
                    Row(verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(LkFormat.bytes(storage?.usedBytes ?: 0), style = lkFont(28, FontWeight.ExtraBold), color = c.text)
                        Text("из ${LkFormat.bytes(storage?.limitBytes ?: 0)}", Modifier.padding(bottom = 3.dp), style = lkFont(15, FontWeight.SemiBold), color = c.muted)
                    }
                    val frac = (storage?.fraction ?: 0.0).toFloat()
                    Box(Modifier.fillMaxWidth().height(6.dp).clip(CircleShape).background(c.track)) {
                        Box(Modifier.fillMaxWidth(frac).height(6.dp).background(c.accent))
                    }
                }
                plans.forEachIndexed { _, p ->
                    PlanCard(p, plans, sub, busyID, onBuy = {
                        busyID = p.id
                        scope.launch {
                            try {
                                sub = repo.purchase(p.id, null)
                                store.refreshCases(); haptics.success(); store.showToast("Тариф «${p.title}» подключён")
                            } catch (e: CancellationException) { throw e } catch (e: Exception) { store.showError(e) }
                            finally { busyID = null }
                        }
                    }, onCancel = { confirmCancel = true })
                }
                Text(
                    "Шифрование одинаково на всех тарифах: сервер не видит содержимое файлов. Оплата проходит через магазин приложений, подписку можно отменить в любой момент.",
                    Modifier.fillMaxWidth().padding(top = 4.dp), style = lkFont(12, FontWeight.Medium), color = c.muted, textAlign = TextAlign.Center,
                )
            }
        }
    }

    if (confirmCancel) {
        AlertDialog(
            onDismissRequest = { confirmCancel = false }, containerColor = c.card,
            title = { Text("Отменить подписку?", style = lkFont(18, FontWeight.ExtraBold), color = c.text) },
            text = { Text("Объём останется до конца оплаченного периода. Файлы не удаляются, но новые не загрузятся, если места не хватит.", style = lkFont(14, FontWeight.Medium), color = c.sub) },
            confirmButton = {
                TextButton({
                    confirmCancel = false
                    scope.launch {
                        try { sub = repo.cancelSubscription(); haptics.success(); store.showToast("Подписка отменена") }
                        catch (e: CancellationException) { throw e } catch (e: Exception) { store.showError(e) }
                    }
                }) { Text("Отменить подписку", color = c.danger, style = lkFont(15, FontWeight.Bold)) }
            },
            dismissButton = { TextButton({ confirmCancel = false }) { Text("Оставить", color = c.accent, style = lkFont(15, FontWeight.Bold)) } },
        )
    }
}

@Composable
private fun PlanCard(p: StoragePlan, plans: List<StoragePlan>, sub: PlanSubscription?, busyID: String?, onBuy: () -> Unit, onCancel: () -> Unit) {
    val c = LocalLk.current
    val current = sub?.planID == p.id && sub.state != SubscriptionState.Expired
    val rank = plans.indexOfFirst { it.id == p.id }.coerceAtLeast(0)
    val curRank = plans.indexOfFirst { it.id == sub?.planID }.coerceAtLeast(0)
    val cancelled = sub?.state == SubscriptionState.Cancelled
    val shape = RoundedCornerShape(22.dp)
    Column(
        Modifier.fillMaxWidth().clip(shape).background(c.card, shape)
            .border(1.dp, if (current) c.accent.copy(alpha = 0.6f) else c.borderSoft, shape).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(p.title, style = lkFont(18, FontWeight.ExtraBold), color = c.text)
            if (current) {
                val col = if (cancelled) c.warn else c.accent
                Text(
                    if (cancelled) "ОТМЕНЁН" else "ТЕКУЩИЙ", Modifier.clip(CircleShape).background(col.copy(alpha = 0.14f)).padding(horizontal = 7.dp, vertical = 3.dp),
                    style = lkFont(10, FontWeight.ExtraBold).copy(letterSpacing = 0.6.sp), color = col,
                )
            }
            Box(Modifier.weight(1f))
            Text(priceText(p), style = lkFont(16, FontWeight.Bold), color = c.text)
        }
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Icon(Icons.Rounded.Storage, null, Modifier.size(16.dp), tint = c.accent)
            Text("${LkFormat.bytes(p.storageBytes)} зашифрованного места", style = lkFont(14, FontWeight.SemiBold), color = c.text2)
        }
        val r = sub?.renewsAt
        if (current && r != null) {
            val d = DateFormat.getDateInstance(DateFormat.MEDIUM, ru).format(Date.from(r))
            Text(if (cancelled) "Действует до $d" else "Продление $d", style = lkFont(12, FontWeight.Medium), color = c.muted)
        }
        if (current) {
            if (p.period != PlanPeriodKind.Free && sub?.state == SubscriptionState.Active) SecondaryButton("Отменить подписку", onCancel, tint = c.danger)
        } else {
            PrimaryButton(
                if (rank > curRank) "Перейти на «${p.title}»" else "Выбрать «${p.title}»",
                onClick = onBuy, enabled = busyID == null, loading = busyID == p.id,
            )
        }
    }
}

private fun priceText(p: StoragePlan): String {
    if (p.period == PlanPeriodKind.Free) return "Бесплатно"
    val v = try {
        NumberFormat.getCurrencyInstance(ru).apply { currency = Currency.getInstance(p.currency) }.format(p.priceMinor / 100.0)
    } catch (_: Exception) { "${p.priceMinor / 100} ${p.currency}" }
    return v + " " + if (p.period == PlanPeriodKind.Year) "/ год" else "/ мес"
}
