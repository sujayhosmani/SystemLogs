package com.systemlogs.tracker.ui.home

import android.os.Bundle
import androidx.appcompat.app.AppCompatActivity
import androidx.fragment.app.Fragment
import com.systemlogs.tracker.R
import com.systemlogs.tracker.databinding.ActivityHomeBinding
import com.systemlogs.tracker.ui.appointments.AppointmentsFragment
import com.systemlogs.tracker.ui.billing.BillingFragment
import com.systemlogs.tracker.ui.dashboard.DashboardFragment
import com.systemlogs.tracker.ui.more.MoreFragment
import com.systemlogs.tracker.ui.patients.PatientsFragment

class HomeActivity : AppCompatActivity() {

    private lateinit var binding: ActivityHomeBinding
    private var activeFragment: Fragment? = null

    private val dashboardFragment by lazy { DashboardFragment() }
    private val appointmentsFragment by lazy { AppointmentsFragment() }
    private val billingFragment by lazy { BillingFragment() }
    private val patientsFragment by lazy { PatientsFragment() }
    private val moreFragment by lazy { MoreFragment() }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityHomeBinding.inflate(layoutInflater)
        setContentView(binding.root)

        if (savedInstanceState == null) {
            switchFragment(dashboardFragment)
        }

        binding.bottomNav.setOnItemSelectedListener { item ->
            when (item.itemId) {
                R.id.nav_dashboard -> switchFragment(dashboardFragment)
                R.id.nav_appointments -> switchFragment(appointmentsFragment)
                R.id.nav_billing -> switchFragment(billingFragment)
                R.id.nav_patients -> switchFragment(patientsFragment)
                R.id.nav_more -> switchFragment(moreFragment)
            }
            true
        }
    }

    private fun switchFragment(fragment: Fragment) {
        if (fragment === activeFragment) return
        supportFragmentManager.beginTransaction()
            .replace(R.id.fragmentContainer, fragment)
            .commit()
        activeFragment = fragment
    }
}
