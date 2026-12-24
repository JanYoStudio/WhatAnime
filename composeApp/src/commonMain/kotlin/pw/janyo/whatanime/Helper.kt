package pw.janyo.whatanime

import org.koin.core.context.startKoin
import pw.janyo.whatanime.module.moduleList

fun initKoin() {
    Configure.debugMode = false
    startKoin {
        modules(moduleList())
    }
}