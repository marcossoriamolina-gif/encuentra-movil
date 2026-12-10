package es.encuentramovil

import android.content.Context

object Settings {
    private const val FILE = "ajustes"

    fun sensitivity(ctx: Context): Int =
        ctx.getSharedPreferences(FILE, Context.MODE_PRIVATE).getInt("sens", 60)

    fun claps(ctx: Context): Int =
        ctx.getSharedPreferences(FILE, Context.MODE_PRIVATE).getInt("claps", 2)

    fun save(ctx: Context, sensitivity: Int, claps: Int) {
        ctx.getSharedPreferences(FILE, Context.MODE_PRIVATE).edit()
            .putInt("sens", sensitivity).putInt("claps", claps).apply()
    }
}
