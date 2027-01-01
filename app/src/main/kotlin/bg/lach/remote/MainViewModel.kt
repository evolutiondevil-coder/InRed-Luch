package bg.lach.remote

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import bg.lach.core.*
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch

sealed interface Screen {
    data object Home : Screen
    data object AddDevice : Screen
    data class Method(val category: Category) : Screen
    data class Brands(val category: Category, val scan: Boolean) : Screen
    data class Models(val category: Category, val brand: String) : Screen
    data class Scan(val category: Category, val brand: String?) : Screen
    data class AcScan(val brand: String?) : Screen
    data class Identify(val category: Category?) : Screen
    data class Preview(val remotes: List<DbRemote>) : Screen
    data class AcPreview(val tables: List<AcTable>, val state: AcState? = null) : Screen
    data class Remote(val deviceId: String) : Screen
    data class Edit(val deviceId: String) : Screen
    data class SceneEdit(val sceneId: String?) : Screen
    data object Settings : Screen
}

class MainViewModel(val blaster: IrBlaster, private val store: Store, val data: Databases, val updater: Updater) : ViewModel() {
    val library: StateFlow<Library> = store.library
    val stack = mutableStateListOf<Screen>(Screen.Home)
    val messages = MutableSharedFlow<String>(extraBufferCapacity = 4)
    /** Расте при всяко излъчване; екраните го ползват за проблясване на индикатора. */
    var beam by mutableIntStateOf(0); private set
    /** Уредът, чийто звук управляват страничните бутони на телефона. */
    var volumeTarget by mutableStateOf<SavedDevice?>(null)
    var runningScene by mutableStateOf<Pair<String, Int>?>(null); private set

    // ------------------------------------------------------------ анимация при отваряне

    /** Анимацията, която върви в момента, или null. */
    var opening by mutableStateOf<OpenStyle?>(null); private set
    var greeted = false; private set

    /** Веднъж на стартиране: завъртане на екрана или връщане от друго приложение не я повтарят. */
    fun greet() { if (!greeted) { greeted = true; play(library.value.settings.opening) } }
    fun play(style: OpenStyle) { opening = when (style) { OpenStyle.NONE -> null; OpenStyle.RANDOM -> OpenStyle.PLAYABLE.random(); else -> style } }
    fun opened() { opening = null }

    // ------------------------------------------------------------ обновяване

    private var updateJob: Job? = null
    private fun updating(block: suspend () -> Unit) { if (updateJob?.isActive != true) updateJob = viewModelScope.launch { block() } }

    /** При всяко отваряне, ако е разрешено в Настройки. */
    fun startUpdates() = updating { updater.start(library.value.settings.updates) }
    fun checkUpdate() = updating { updater.check() }
    /** Тегли, ако още не е свалено, и отваря прозореца за инсталиране. */
    fun loadUpdate() { val r = updater.state.value.release ?: return; if (updater.state.value is Update.Loading) return
        updateJob?.cancel(); updateJob = null; updating { if (updater.load(r)) updater.install(r) } } // проверката в момента не бива да спира бутона
    fun stopUpdate() { updateJob?.cancel() }

    // ------------------------------------------------------------ посока на екрана

    /** Екранът е обърнат на 180°, за да сочи предавателят (долният USB порт) към уреда. */
    var flipped by mutableStateOf(false); private set
    private var lastHeld: Boolean? = null

    /** От сензора: [up] е true, когато USB портът сочи нагоре/напред. Реагира само на промяна, за да не отменя ръчното обръщане. */
    fun held(up: Boolean) { if (up == lastHeld) return; lastHeld = up; if (library.value.settings.hold == HoldMode.AUTO) flipped = up }

    /** Ръчният бутон. В автоматичен режим важи до следващото завъртане на телефона. */
    fun flip() {
        flipped = !flipped
        if (library.value.settings.hold != HoldMode.AUTO) settings { it.copy(hold = if (flipped) HoldMode.FLIPPED else HoldMode.NORMAL) }
    }

    fun hold(m: HoldMode) { settings { it.copy(hold = m) }; flipped = when (m) { HoldMode.FLIPPED -> true; HoldMode.NORMAL -> false; HoldMode.AUTO -> lastHeld ?: flipped } }

    init { flipped = store.library.value.settings.hold == HoldMode.FLIPPED }

    private var toggle = false
    private val acSent = HashMap<String, AcState>()
    private var acJob: Job? = null
    private var sceneJob: Job? = null
    private var volumeJob: Job? = null

    fun open(s: Screen) { stack += s }
    fun back(): Boolean { if (stack.size <= 1) return false; stack.removeAt(stack.lastIndex); return true }
    /** Връща се до началния екран и по желание отваря друг. */
    fun home(then: Screen? = null) { while (stack.size > 1) stack.removeAt(stack.lastIndex); then?.let { stack += it } }
    fun say(text: String) { messages.tryEmit(text) }

    // ------------------------------------------------------------ излъчване

    suspend fun transmit(signal: IrSignal): Boolean = try {
        beam++
        blaster.send(signal); true
    } catch (e: BlasterException) { say(e.message!!); false }

    /** [fresh] е false, докато бутонът се държи натиснат. */
    suspend fun press(code: IrCode, fresh: Boolean = true): Boolean {
        if (fresh) toggle = !toggle
        return transmit(code.press(toggle))
    }

    fun tap(code: IrCode) { viewModelScope.launch { press(code) } }

    fun volume(up: Boolean, repeat: Boolean): Boolean {
        val d = volumeTarget ?: return false
        if (!library.value.settings.volumeKeys) return false
        // При обърнат телефон горният страничен бутон е този, който иначе е „надолу“.
        val b = d.button(if (up != flipped) Key.VOL_UP else Key.VOL_DOWN) ?: return false
        if (volumeJob?.isActive != true) volumeJob = viewModelScope.launch { press(b.code, !repeat) }
        return true
    }

    // ------------------------------------------------------------ климатик

    suspend fun table(d: SavedDevice): AcTable? = d.acTable?.let { data.ac.await().table(it) }

    /** Запомня новото състояние и го изпраща след кратко изчакване, за да не се праща всеки междинен градус. */
    fun setAc(d: SavedDevice, state: AcState) {
        val before = acSent[d.id] ?: d.acState
        acSent.putIfAbsent(d.id, d.acState)
        store.update { l -> l.device(d.id)?.let { l.put(it.copy(acState = state)) } ?: l }
        if (!state.power && !before.power && !d.acState.power) return
        acJob?.cancel()
        acJob = viewModelScope.launch {
            if (before.power == state.power) delay(350)
            val t = table(d) ?: return@launch
            sendAc(t, before, state).also { if (it) acSent[d.id] = state }
        }
    }

    suspend fun sendAc(t: AcTable, old: AcState, new: AcState): Boolean {
        val s = t.signals(old, new)
        for ((i, x) in s.withIndex()) { if (i > 0) delay(400); if (!transmit(x)) return false }
        return s.isNotEmpty()
    }

    fun acExtra(d: SavedDevice, name: String) { viewModelScope.launch { table(d)?.extra(name)?.let { transmit(it) } } }

    fun power(d: SavedDevice) {
        if (d.acTable != null) setAc(d, d.acState.copy(power = !d.acState.power))
        else d.powerButton?.let { tap(it.code) } ?: say("Това дистанционно няма бутон за включване.")
    }

    // ------------------------------------------------------------ сцени

    fun runScene(s: Scene) {
        if (runningScene?.first == s.id) { sceneJob?.cancel(); return }
        sceneJob?.cancel()
        sceneJob = viewModelScope.launch {
            try {
                for ((i, step) in s.steps.withIndex()) {
                    runningScene = s.id to i
                    val d = library.value.device(step.deviceId) ?: continue
                    val ok = if (step.ac != null) {
                        val t = table(d) ?: continue
                        sendAc(t, d.acState, step.ac!!).also { sent ->
                            if (sent) { acSent[d.id] = step.ac!!; store.update { l -> l.device(d.id)?.let { l.put(it.copy(acState = step.ac!!)) } ?: l } }
                        }
                    } else d.buttons.firstOrNull { it.id == step.buttonId }?.let { press(it.code) } ?: continue
                    if (!ok) return@launch
                    if (i < s.steps.lastIndex) delay(step.waitMs)
                }
            } finally { runningScene = null }
        }
    }

    // ------------------------------------------------------------ учене

    sealed interface Heard { data class Code(val code: IrCode) : Heard; data object Nothing : Heard; data object Noise : Heard; data class Error(val text: String) : Heard }

    suspend fun listen(timeoutMs: Long = 20_000): Heard = try {
        val raw = blaster.learn(timeoutMs)
        if (raw == null) Heard.Nothing else Learned.toCode(raw)?.let { Heard.Code(it) } ?: Heard.Noise
    } catch (e: CancellationException) { throw e } catch (e: BlasterException) { Heard.Error(e.message!!) }

    // ------------------------------------------------------------ промени

    fun update(change: (Library) -> Library) = store.update(change)
    fun settings(change: (Settings) -> Settings) = store.update { it.copy(settings = change(it.settings)) }

    fun saveDevice(d: SavedDevice) { store.update { it.put(d) } }

    fun freeName(base: String): String {
        val used = library.value.devices.map { it.name }
        return if (base !in used) base else generateSequence(2) { it + 1 }.map { "$base $it" }.first { it !in used }
    }

    /** Прочита .ir файл и добавя ново дистанционно. */
    fun importIr(text: String, fileName: String, category: Category): Boolean {
        val b = runCatching { IrFile.parse(text) }.getOrDefault(emptyList())
        if (b.isEmpty()) { say("Във файла няма познати инфрачервени кодове."); return false }
        val used = HashSet<Key>()
        val d = SavedDevice(name = freeName(fileName.substringBeforeLast('.').replace('_', ' ')), category = category,
            buttons = b.map { x -> val k = x.key?.takeIf { used.add(it) }; SavedButton(k?.bg ?: prettyName(x.name), x.code, k) })
        saveDevice(d); home(Screen.Remote(d.id)); return true
    }

    fun restore(text: String) {
        runCatching { Library.parse(text) }.onSuccess { l -> store.update { l.copy(settings = l.settings.copy(welcomeSeen = true)) }; say("Възстановени уреди: ${l.devices.size}") }
            .onFailure { say("Файлът не е архив на „Лъч“.") }
    }
}
