package com.systemlogs.tracker.auth

import android.content.Intent
import android.os.Bundle
import android.view.View
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.lifecycleScope
import com.systemlogs.tracker.data.api.ApiClient
import com.systemlogs.tracker.data.model.LoginRequest
import com.systemlogs.tracker.databinding.ActivityLoginBinding
import com.systemlogs.tracker.ui.home.HomeActivity
import kotlinx.coroutines.launch

class LoginActivity : AppCompatActivity() {

    private lateinit var binding: ActivityLoginBinding

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityLoginBinding.inflate(layoutInflater)
        setContentView(binding.root)

        AuthManager.init(this)

        if (AuthManager.isLoggedIn() && AuthManager.getApiBaseUrl().isNotBlank()) {
            ApiClient.init(AuthManager.getApiBaseUrl())
            navigateToHome()
            return
        }

        val savedUrl = AuthManager.getApiBaseUrl()
        if (savedUrl.isNotBlank()) {
            binding.editServerUrl.setText(savedUrl)
        }

        binding.btnLogin.setOnClickListener { attemptLogin() }
    }

    private fun attemptLogin() {
        val serverUrl = binding.editServerUrl.text.toString().trim()
        val identifier = binding.editIdentifier.text.toString().trim()
        val password = binding.editPassword.text.toString()

        if (serverUrl.isBlank()) {
            binding.layoutServerUrl.error = "Server URL required"
            return
        }
        if (identifier.isBlank()) {
            binding.layoutIdentifier.error = "Email or phone required"
            return
        }
        if (password.isBlank()) {
            binding.layoutPassword.error = "Password required"
            return
        }

        binding.layoutServerUrl.error = null
        binding.layoutIdentifier.error = null
        binding.layoutPassword.error = null

        setLoading(true)

        AuthManager.saveApiBaseUrl(serverUrl)
        ApiClient.reinitialize(serverUrl)

        lifecycleScope.launch {
            try {
                val loginResponse = ApiClient.authApi.login(LoginRequest(identifier, password))
                if (!loginResponse.isSuccessful) {
                    setLoading(false)
                    Toast.makeText(this@LoginActivity, "Login failed: ${loginResponse.code()}", Toast.LENGTH_LONG).show()
                    return@launch
                }

                val auth = loginResponse.body()!!
                AuthManager.saveTokens(auth.token, auth.refreshToken)

                val meResponse = ApiClient.authApi.me()
                if (meResponse.isSuccessful) {
                    AuthManager.saveUser(meResponse.body()!!)
                }

                setLoading(false)
                navigateToHome()
            } catch (e: Exception) {
                setLoading(false)
                Toast.makeText(this@LoginActivity, "Error: ${e.message}", Toast.LENGTH_LONG).show()
            }
        }
    }

    private fun setLoading(loading: Boolean) {
        binding.progressBar.visibility = if (loading) View.VISIBLE else View.GONE
        binding.btnLogin.isEnabled = !loading
    }

    private fun navigateToHome() {
        startActivity(Intent(this, HomeActivity::class.java))
        finish()
    }
}
