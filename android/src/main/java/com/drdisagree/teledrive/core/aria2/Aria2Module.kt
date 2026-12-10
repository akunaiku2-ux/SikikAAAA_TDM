package com.drdisagree.teledrive.core.aria2

import org.koin.dsl.module

val aria2Module = module {
    single<Aria2Controller> { AndroidAria2Controller(get()) }
}
