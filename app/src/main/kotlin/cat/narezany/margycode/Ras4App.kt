package cat.narezany.margycode

import android.app.Application
import cat.narezany.margycode.engine.Engine
import cat.narezany.margycode.mcp.BuiltinMcp
import cat.narezany.margycode.phone.PhoneControl

/** Application-scoped so a re-created activity meets the same running opencode, not a second copy. */
class Ras4App : Application() {
    val engine: Engine by lazy { Engine(this) }
    val builtin: BuiltinMcp by lazy { BuiltinMcp(this) }

    override fun onCreate() {
        super.onCreate()
        PhoneControl.init(this)
    }
}
