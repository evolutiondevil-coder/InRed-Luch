package bg.lach.remote.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import bg.lach.core.Release
import bg.lach.remote.MainViewModel
import bg.lach.remote.Update
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

private fun Update.about(r: Release): String = when (this) {
    is Update.Loading -> "Тегля… ${(part * 100).roundToInt()}%"
    is Update.Ready -> "Готова е. Потвърди в прозореца на Android."
    is Update.Failed -> text
    else -> "${"%.1f".format(r.size / 1e6).replace('.', ',')} MB. Уредите и настройките ти остават."
}

/** Ред за чакаща нова версия: на началния екран и в Настройки. Отваря прозореца с нея. */
@Composable
fun UpdateRow(vm: MainViewModel, modifier: Modifier = Modifier) {
    val u by vm.updater.state.collectAsState(); val r = u.release ?: return
    Box(modifier) { RowItem("Нова версия ${r.version}", if (u is Update.Found) "Докосни, за да я инсталираш" else u.about(r), Icons.Rounded.SystemUpdate, highlight = true) { vm.updater.open() } }
}

/** Прозорецът с новата версия. Отваря се сам при стартиране. */
@Composable
fun UpdateSheet(vm: MainViewModel) {
    val u by vm.updater.state.collectAsState(); val r = u.release ?: return
    val pm = LocalContext.current.packageManager; val first = remember(u::class) { !pm.canRequestPackageInstalls() }
    val c = MaterialTheme.colorScheme; val look = LocalLook.current; val scope = rememberCoroutineScope()
    val sheet = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ModalBottomSheet({ vm.updater.later() }, sheetState = sheet) {
        Column(Modifier.verticalScroll(rememberScrollState()).padding(horizontal = 20.dp).bottomSafe().padding(bottom = 16.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Logo(60.dp); Spacer(Modifier.width(16.dp))
                Column(Modifier.weight(1f)) {
                    Text("Нова версия ${r.version}", style = MaterialTheme.typography.headlineSmall)
                    Text(u.about(r), style = MaterialTheme.typography.bodyMedium, color = if (u is Update.Failed) look.danger else c.onSurfaceVariant)
                }
            }
            if (r.news.isNotEmpty()) Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(c.surfaceContainerHigh).padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Какво е ново", style = MaterialTheme.typography.titleSmall)
                for (n in r.news.take(4)) Row { Text("•", Modifier.width(16.dp), color = look.accent.b, style = MaterialTheme.typography.bodyMedium); Text(n, style = MaterialTheme.typography.bodyMedium) }
            }
            // Android 11 дори затваря приложението, докато разрешението се дава за пръв път
            if (u is Update.Found && first) Text("Първия път Android ще поиска да разрешиш на „Лъч“ да инсталира приложения и може да го затвори за момент. Това е нормално.", style = MaterialTheme.typography.bodySmall, color = c.onSurfaceVariant)
            (u as? Update.Loading)?.let { x -> LinearProgressIndicator({ x.part }, Modifier.fillMaxWidth().height(6.dp)) }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (u is Update.Loading) QuietButton("Спри", Modifier.weight(1f), Icons.Rounded.Close) { vm.stopUpdate() }
                else {
                    QuietButton("По-късно", Modifier.weight(1f)) { scope.launch { sheet.hide() }.invokeOnCompletion { vm.updater.later() } }
                    BeamButton(when (u) { is Update.Ready -> "Инсталирай"; is Update.Failed -> "Опитай пак"; else -> "Обнови" }, Modifier.weight(1.3f)) { vm.loadUpdate() }
                }
            }
        }
    }
}
