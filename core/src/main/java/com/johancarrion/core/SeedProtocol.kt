package com.johancarrion.core

import android.content.Context
import android.net.Uri

/**
 * Traspaso de la sesión del navegador a la app instalada.
 * El navegador expone un ContentProvider que solo responde a la app cuyo paquete se pide (se comprueba
 * el paquete que llama), y entrega la sesión una vez. Así la sesión nunca viaja dentro del APK.
 */
object SeedProtocol {
    const val BROWSER_PACKAGE = "com.johancarrion.instaladorpwa"
    const val AUTHORITY = "$BROWSER_PACKAGE.seed"
    const val METHOD_TAKE = "take"
    const val METHOD_DONE = "done"
    const val KEY_JSON = "json"

    /** Lado de la app instalada: pide su sesión al navegador (null si no hay). */
    fun take(ctx: Context): String? = call(ctx, METHOD_TAKE)?.getString(KEY_JSON)

    /** Lado de la app instalada: confirma que la sesión ya se aplicó; el navegador la borra. */
    fun done(ctx: Context) {
        call(ctx, METHOD_DONE)
    }

    private fun call(ctx: Context, method: String) = try {
        ctx.contentResolver.call(Uri.parse("content://$AUTHORITY"), method, ctx.packageName, null)
    } catch (_: Exception) {
        null
    }
}
