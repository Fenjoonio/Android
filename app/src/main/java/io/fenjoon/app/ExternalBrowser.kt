package io.fenjoon.app

import android.content.ActivityNotFoundException
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.widget.Toast
import androidx.browser.customtabs.CustomTabsCallback
import androidx.browser.customtabs.CustomTabsClient
import androidx.browser.customtabs.CustomTabsIntent
import androidx.browser.customtabs.CustomTabsService.RELATION_USE_AS_ORIGIN
import androidx.browser.customtabs.CustomTabsServiceConnection
import androidx.browser.customtabs.CustomTabsSession

// The deployed backend still hands out checkout links on payment.fenjoon.io, which
// ZarinPal's edge doesn't serve (it routes by Host header and 404s unknown hostnames).
// Rewriting to the real gateway host keeps payments working regardless of what the
// API returns.
private const val ZARINPAL_CHECKOUT_HOST = "payment.fenjoon.io"
private const val ZARINPAL_GATEWAY_HOST = "payment.zarinpal.com"

internal class ExternalBrowser(private val context: Context, private val sourceOrigin: Uri) {
    private val handler = Handler(Looper.getMainLooper())
    private var connection: BrowserConnection? = null

    fun open(url: Uri, fromFenjoon: Boolean) {
        val target = url.withZarinPalGatewayHost()
        if (!fromFenjoon) {
            openDefault(target)
            return
        }
        // Platform links open the app that claims them (e.g. the Instagram app for a
        // post link) instead of a browser; payment links are claimed by no app, so the
        // Custom Tabs path below handles them.
        if (openAppLink(target)) return

        val browser = CustomTabsClient.getPackageName(context, null)
        if (browser == null) {
            openDefault(target)
            return
        }

        if (connection?.browser != browser) dispose()
        val active = connection ?: BrowserConnection(browser).also { connection = it }
        active.open(target)
    }

    fun dispose() {
        connection?.close()
    }

    private fun openAppLink(url: Uri): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return false
        val intent = Intent(Intent.ACTION_VIEW, url).apply {
            addCategory(Intent.CATEGORY_BROWSABLE)
            addFlags(Intent.FLAG_ACTIVITY_REQUIRE_NON_BROWSER or Intent.FLAG_ACTIVITY_REQUIRE_DEFAULT)
        }
        return try {
            context.startActivity(intent)
            true
        } catch (_: ActivityNotFoundException) {
            false
        }
    }

    private fun openDefault(url: Uri) {
        try {
            context.startActivity(Intent(Intent.ACTION_VIEW, url))
        } catch (_: ActivityNotFoundException) {
            Toast.makeText(context, R.string.external_link_unavailable, Toast.LENGTH_LONG).show()
        }
    }

    private fun Uri.withZarinPalGatewayHost(): Uri {
        if (!host.equals(ZARINPAL_CHECKOUT_HOST, ignoreCase = true)) return this
        return buildUpon().authority(ZARINPAL_GATEWAY_HOST).build()
    }

    private inner class BrowserConnection(val browser: String) : CustomTabsServiceConnection() {
        private var pending: Uri? = null
        private var bound = false
        private var session: CustomTabsSession? = null
        private val timeout = Runnable { finish(false) }

        fun open(target: Uri) {
            if (pending != null) {
                pending = target
                return
            }
            session?.let {
                launch(it, target)
                return
            }

            pending = target
            bound = try {
                CustomTabsClient.bindCustomTabsService(context, browser, this)
            } catch (_: SecurityException) {
                false
            }
            if (bound) handler.postDelayed(timeout, VERIFICATION_TIMEOUT_MS) else finish(false)
        }

        override fun onCustomTabsServiceConnected(name: ComponentName, client: CustomTabsClient) {
            if (pending == null) return
            client.warmup(0)
            session = client.newSession(object : CustomTabsCallback() {
                override fun onRelationshipValidationResult(
                    relation: Int,
                    requestedOrigin: Uri,
                    result: Boolean,
                    extras: Bundle?
                ) {
                    if (relation == RELATION_USE_AS_ORIGIN &&
                        requestedOrigin.scheme == sourceOrigin.scheme &&
                        requestedOrigin.encodedAuthority == sourceOrigin.encodedAuthority
                    ) {
                        finish(result)
                    }
                }
            })
            if (session?.validateRelationship(RELATION_USE_AS_ORIGIN, sourceOrigin, null) != true) {
                finish(false)
            }
        }

        override fun onServiceDisconnected(name: ComponentName) {
            val target = pending
            close()
            target?.let { openDefault(it) }
        }

        private fun finish(verified: Boolean) {
            val target = pending ?: return
            pending = null
            handler.removeCallbacks(timeout)
            val verifiedSession = session.takeIf { verified }
            if (verifiedSession != null) {
                launch(verifiedSession, target)
            } else {
                close()
                openDefault(target)
            }
        }

        private fun launch(verifiedSession: CustomTabsSession, target: Uri) {
            val tab = CustomTabsIntent.Builder(verifiedSession).build()
            tab.intent.putExtra(Intent.EXTRA_REFERRER, sourceOrigin)
            try {
                tab.launchUrl(context, target)
            } catch (_: ActivityNotFoundException) {
                close()
                openDefault(target)
            }
        }

        fun close() {
            pending = null
            session = null
            handler.removeCallbacks(timeout)
            if (bound) {
                context.unbindService(this)
                bound = false
            }
            if (connection === this) connection = null
        }
    }
}

private const val VERIFICATION_TIMEOUT_MS = 8_000L
