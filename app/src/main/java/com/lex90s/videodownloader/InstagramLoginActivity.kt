package com.lex90s.videodownloader

import android.annotation.SuppressLint
import android.os.Bundle
import android.webkit.CookieManager
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView

/**
 * Shows Instagram's real login page inside the app. As soon as you're logged
 * in, it saves the login (see [InstagramLogin]) and closes itself.
 */
class InstagramLoginActivity : ComponentActivity() {

    /** Stops us saving and closing twice if several pages finish loading. */
    private var done = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        setContent {
            val colors = if (isSystemInDarkTheme()) darkColorScheme() else lightColorScheme()
            MaterialTheme(colorScheme = colors) {
                Scaffold(modifier = Modifier.fillMaxSize()) { innerPadding ->
                    Column(Modifier.fillMaxSize().padding(innerPadding)) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text("Log in to Instagram", style = MaterialTheme.typography.titleMedium)
                            TextButton(onClick = { finish() }) { Text("Cancel") }
                        }
                        AndroidView(
                            modifier = Modifier.fillMaxSize(),
                            factory = { context -> createLoginPage(context) }
                        )
                    }
                }
            }
        }
    }

    @SuppressLint("SetJavaScriptEnabled") // Instagram's login page needs JavaScript.
    private fun createLoginPage(context: android.content.Context): WebView {
        val page = WebView(context)
        page.settings.javaScriptEnabled = true
        page.settings.domStorageEnabled = true
        // Look like a normal phone browser. Some sites refuse logins from pages
        // that say they're inside an app.
        page.settings.userAgentString = page.settings.userAgentString.replace("; wv", "")
        CookieManager.getInstance().setAcceptCookie(true)
        CookieManager.getInstance().setAcceptThirdPartyCookies(page, true)

        page.webViewClient = object : WebViewClient() {
            override fun onPageFinished(view: WebView?, url: String?) {
                // Every time a page finishes loading, check whether you're logged in yet.
                CookieManager.getInstance().flush()
                if (!done && InstagramLogin.saveFromWebView(this@InstagramLoginActivity)) {
                    done = true
                    Toast.makeText(
                        this@InstagramLoginActivity, "Logged in to Instagram", Toast.LENGTH_SHORT
                    ).show()
                    finish()
                }
            }
        }
        page.loadUrl("https://www.instagram.com/accounts/login/")
        return page
    }
}
