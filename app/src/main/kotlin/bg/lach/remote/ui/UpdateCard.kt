package bg.lach.remote.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import bg.lach.remote.MainViewModel
import bg.lach.remote.Update
import kotlin.math.roundToInt

/** Картата за нова версия: на началния екран и в Настройки. Без нова версия не се вижда. */
@Composable
fun UpdateCard(vm: MainViewModel, modifier: Modifier = Modifier) {
    val u by vm.updater.state.collectAsState(); val r = u.release ?: return
    val pm = LocalContext.current.packageManager; val first = remember(u::class) { !pm.canRequestPackageInstalls() }
    val c = MaterialTheme.colorScheme; val look = LocalLook.current; val shape = RoundedCornerShape(24.dp)
    Column(modifier.fillMaxWidth().clip(shape).background(c.surfaceContainer).border(1.5.dp, look.beam, shape).padding(16.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(44.dp).clip(CircleShape).background(look.beam), contentAlignment = Alignment.Center) { Icon(Icons.Rounded.SystemUpdate, null, tint = look.onBeam) }
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f)) {
                Text("Нова версия ${r.version}", style = MaterialTheme.typography.titleMedium)
                Text(when (val x = u) {
                    is Update.Loading -> "Тегля… ${(x.part * 100).roundToInt()}%"
                    is Update.Ready -> "Готова е. Потвърди в прозореца на Android."
                    is Update.Failed -> x.text
                    else -> "${"%.1f".format(r.size / 1e6).replace('.', ',')} MB. Уредите и настройките ти остават."
                }, style = MaterialTheme.typography.bodyMedium, color = if (u is Update.Failed) look.danger else c.onSurfaceVariant)
            }
        }
        if (u is Update.Found && r.news.isNotEmpty()) Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            for (n in r.news.take(4)) Row { Text("•", Modifier.width(16.dp), color = look.accent.b, style = MaterialTheme.typography.bodyMedium); Text(n, style = MaterialTheme.typography.bodyMedium) }
        }
        // Android 11 дори затваря приложението, докато разрешението се дава за пръв път
        if (u is Update.Found && first) Text("Първия път Android ще поиска да разрешиш на „Лъч“ да инсталира приложения и може да го затвори за момент. Това е нормално.", style = MaterialTheme.typography.bodySmall, color = c.onSurfaceVariant)
        (u as? Update.Loading)?.let { x -> LinearProgressIndicator({ x.part }, Modifier.fillMaxWidth().height(6.dp)) }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            if (u is Update.Loading) QuietButton("Спри", Modifier.weight(1f), Icons.Rounded.Close) { vm.stopUpdate() }
            else {
                QuietButton("По-късно", Modifier.weight(1f)) { vm.updater.later() }
                BeamButton(when (u) { is Update.Ready -> "Инсталирай"; is Update.Failed -> "Опитай пак"; else -> "Обнови" }, Modifier.weight(1.3f)) { vm.loadUpdate() }
            }
        }
    }
}
