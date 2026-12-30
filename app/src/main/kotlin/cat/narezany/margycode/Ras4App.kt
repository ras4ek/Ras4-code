package cat.narezany.margycode

import android.app.Application
import cat.narezany.margycode.engine.Engine

/** Application-scoped so a re-created activity meets the same running opencode, not a second copy. */
class Ras4App : Application() {
    val engine: Engine by lazy { Engine(this) }
}
