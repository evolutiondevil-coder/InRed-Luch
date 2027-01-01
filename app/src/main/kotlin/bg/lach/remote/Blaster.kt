package bg.lach.remote

import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.hardware.usb.UsbConstants
import android.hardware.usb.UsbDevice
import android.hardware.usb.UsbDeviceConnection
import android.hardware.usb.UsbEndpoint
import android.hardware.usb.UsbInterface
import android.hardware.usb.UsbManager
import androidx.core.content.ContextCompat
import bg.lach.core.BlasterException
import bg.lach.core.ElkCodec
import bg.lach.core.ElkDriver
import bg.lach.core.IrSignal
import bg.lach.core.UsbPipe
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.concurrent.Executors

sealed interface BlasterState {
    data object Unplugged : BlasterState
    data object NeedsPermission : BlasterState
    data object Connecting : BlasterState
    data class Ready(val model: String, val usbId: String, val identity: String) : BlasterState
    data class Failed(val reason: String) : BlasterState
}

/** Това, което екраните виждат от предавателя; в тестовете се подменя. */
interface IrBlaster {
    val state: StateFlow<BlasterState>
    /** [again] = човекът е натиснал „Разреши“; иначе системният въпрос излиза само веднъж на включване. */
    fun connect(again: Boolean = true)
    suspend fun send(signal: IrSignal)
    /** Връща null, ако времето изтече. Спира при отмяна на корутината. */
    suspend fun learn(timeoutMs: Long): IntArray?
}

class UsbBlaster(private val context: Context) : IrBlaster {
    private val usb = context.getSystemService(Context.USB_SERVICE) as UsbManager
    // Всичко към предавателя минава през една нишка, за да не се смесват пакети.
    private val thread = Executors.newSingleThreadExecutor { Thread(it, "blaster") }.asCoroutineDispatcher()
    private val scope = CoroutineScope(SupervisorJob() + thread)
    override val state = MutableStateFlow<BlasterState>(BlasterState.Unplugged)

    private class Session(val device: UsbDevice, val connection: UsbDeviceConnection, val driver: ElkDriver, val port: UsbInterface)
    private var session: Session? = null
    private var asked: String? = null

    init {
        val filter = IntentFilter().apply { addAction(PERMISSION); addAction(UsbManager.ACTION_USB_DEVICE_ATTACHED); addAction(UsbManager.ACTION_USB_DEVICE_DETACHED) }
        ContextCompat.registerReceiver(context, object : BroadcastReceiver() {
            override fun onReceive(c: Context, i: Intent) {
                if (i.action == UsbManager.ACTION_USB_DEVICE_DETACHED) scope.launch { if (find() == null) { close(); asked = null; state.value = BlasterState.Unplugged } }
                else open(ask = Ask.NEVER)
            }
        }, filter, ContextCompat.RECEIVER_NOT_EXPORTED)
        open(ask = Ask.NEVER)
    }

    private fun find(): UsbDevice? = usb.deviceList.values.firstOrNull { it.vendorId == ElkCodec.VENDOR }

    private enum class Ask { NEVER, ONCE, ALWAYS }

    override fun connect(again: Boolean) = open(if (again) Ask.ALWAYS else Ask.ONCE)

    private fun open(ask: Ask) {
        scope.launch {
            val d = find()
            if (d == null) { close(); state.value = BlasterState.Unplugged; return@launch }
            if (session?.device?.deviceName == d.deviceName && state.value is BlasterState.Ready) return@launch
            if (!usb.hasPermission(d)) {
                state.value = BlasterState.NeedsPermission
                // При включване Android сам пита „Отвори с…“, затова тук не се пита втори път.
                if (ask == Ask.ALWAYS || (ask == Ask.ONCE && asked != d.deviceName)) {
                    asked = d.deviceName
                    val intent = Intent(PERMISSION).setPackage(context.packageName)
                    usb.requestPermission(d, PendingIntent.getBroadcast(context, 0, intent, PendingIntent.FLAG_MUTABLE or PendingIntent.FLAG_UPDATE_CURRENT))
                }
                return@launch
            }
            start(d)
        }
    }

    private fun start(d: UsbDevice) {
        close()
        state.value = BlasterState.Connecting
        try {
            val (port, ends) = (0 until d.interfaceCount).map { d.getInterface(it) }.firstNotNullOfOrNull { i -> endpoints(i)?.let { i to it } }
                ?: throw BlasterException("Непознат модел предавател.")
            val c = usb.openDevice(d) ?: throw BlasterException("Телефонът не даде достъп до предавателя.")
            if (!c.claimInterface(port, true)) { c.close(); throw BlasterException("Друго приложение ползва предавателя. Затвори го и опитай пак.") }
            val driver = ElkDriver(Pipe(c, ends.first, ends.second))
            session = Session(d, c, driver, port)
            driver.connect()
            state.value = BlasterState.Ready(MODELS[d.productId] ?: "ELKsmart / Ocrustar", "%04X:%04X".format(d.vendorId, d.productId), driver.identity)
        } catch (e: Exception) {
            close(); state.value = BlasterState.Failed(e.message ?: "Неуспешна връзка с предавателя.")
        }
    }

    private fun endpoints(i: UsbInterface): Pair<UsbEndpoint, UsbEndpoint>? {
        val all = (0 until i.endpointCount).map { i.getEndpoint(it) }.filter { it.type == UsbConstants.USB_ENDPOINT_XFER_BULK || it.type == UsbConstants.USB_ENDPOINT_XFER_INT }
        val out = all.firstOrNull { it.direction == UsbConstants.USB_DIR_OUT } ?: return null
        val inp = all.firstOrNull { it.direction == UsbConstants.USB_DIR_IN } ?: return null
        return out to inp
    }

    private fun close() {
        session?.run { runCatching { connection.releaseInterface(port) }; runCatching { connection.close() } }
        session = null
    }

    private fun driver() = session?.driver ?: throw BlasterException(
        if (state.value == BlasterState.NeedsPermission) "Разреши достъпа до предавателя." else "Включи IR предавателя в телефона.")

    override suspend fun send(signal: IrSignal) = guarded { it.send(signal) }

    override suspend fun learn(timeoutMs: Long): IntArray? = withContext(thread) { val job = this; guardedHere { it.learn(timeoutMs) { !job.isActive } } }

    private suspend fun <T> guarded(block: (ElkDriver) -> T): T = withContext(thread) { guardedHere(block) }

    private fun <T> guardedHere(block: (ElkDriver) -> T): T {
        val d = driver()
        try { return block(d) } catch (e: BlasterException) { close(); state.value = if (find() == null) BlasterState.Unplugged else BlasterState.Failed(e.message!!); throw e }
    }

    /** Чете по един USB пакет: при по-голям буфер Android губи получените данни, ако времето изтече. */
    private class Pipe(val c: UsbDeviceConnection, val out: UsbEndpoint, val inp: UsbEndpoint) : UsbPipe {
        private val buf = ByteArray(inp.maxPacketSize.coerceAtLeast(64))
        override fun write(data: ByteArray, timeoutMs: Int) = c.bulkTransfer(out, data, data.size, timeoutMs) == data.size
        override fun read(timeoutMs: Int): ByteArray? { val n = c.bulkTransfer(inp, buf, inp.maxPacketSize, timeoutMs); return if (n > 0) buf.copyOf(n) else null }
    }

    private companion object {
        const val PERMISSION = "bg.lach.remote.USB_PERMISSION"
        val MODELS = mapOf(0x0184 to "Ocrustar EKX5S-T", 0x0195 to "Ocrustar EKX4S", 0x0134 to "Ocrustar EKX5S")
    }
}
