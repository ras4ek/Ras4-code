package com.ras4ek.ras4code

import android.app.Application
import com.ras4ek.ras4code.engine.Engine
import com.ras4ek.ras4code.mcp.BuiltinMcp
import com.ras4ek.ras4code.phone.PhoneControl

/** Application-scoped so a re-created activity meets the same running opencode, not a second copy. */
class Ras4App : Application() {
    val engine: Engine by lazy { Engine(this) }
    val builtin: BuiltinMcp by lazy { BuiltinMcp(this) }

    override fun onCreate() {
        super.onCreate()
        PhoneControl.init(this)
    }
}
