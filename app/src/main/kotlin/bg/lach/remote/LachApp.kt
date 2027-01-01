package bg.lach.remote

import android.app.Application
import bg.lach.core.AcDb
import bg.lach.core.CodeDb
import bg.lach.core.Library
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.io.File
import java.io.InputStream

open class LachApp : Application() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    val store by lazy { Store(File(filesDir, "library.json"), scope) }
    val data by lazy { Databases(scope) { assets.open(it) } }
    val blaster by lazy { UsbBlaster(this) }
    open val updater by lazy { Updater(this) }
}

/** Вградените бази се зареждат веднъж, във фонов режим. */
class Databases(scope: CoroutineScope, open: (String) -> InputStream) {
    val codes: Deferred<CodeDb> = scope.async(Dispatchers.IO) { CodeDb(open("codes.bin")) }
    val ac: Deferred<AcDb> = scope.async(Dispatchers.IO) { AcDb(open("ac.bin")) }
}

/** Уредите, сцените и настройките: един файл в личната папка на приложението. */
class Store(private val file: File, scope: CoroutineScope) {
    private val current = MutableStateFlow(load())
    val library: StateFlow<Library> = current
    private val dirty = Channel<Unit>(Channel.CONFLATED)

    init { scope.launch(Dispatchers.IO) { for (x in dirty) save(current.value) } }

    private fun load(): Library {
        if (!file.exists()) return Library()
        return runCatching { Library.parse(file.readText()) }.getOrElse {
            // Повреденият файл се пази настрана, вместо да се презапише.
            file.copyTo(File(file.parentFile, "library.bad.json"), overwrite = true); Library()
        }
    }

    private fun save(l: Library) {
        val tmp = File(file.parentFile, file.name + ".tmp")
        tmp.outputStream().use { it.write(Library.encode(l).toByteArray()); it.fd.sync() }
        if (!tmp.renameTo(file)) { file.delete(); tmp.renameTo(file) }
    }

    fun update(change: (Library) -> Library) { current.update(change); dirty.trySend(Unit) }
}
