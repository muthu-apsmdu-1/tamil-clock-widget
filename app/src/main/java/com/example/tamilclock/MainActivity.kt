package com.example.tamilclock

import android.app.DatePickerDialog
import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.graphics.Color
import android.os.Bundle
import android.util.TypedValue
import android.view.View
import android.widget.LinearLayout
import android.widget.TextView
import androidx.activity.OnBackPressedCallback
import androidx.appcompat.app.AppCompatActivity
import androidx.cardview.widget.CardView
import androidx.viewpager2.widget.ViewPager2
import java.util.Calendar

class MainActivity : AppCompatActivity() {

    private lateinit var pagerAdapter: MainPagerAdapter
    private lateinit var viewPager: ViewPager2

    val selectedCalendar: Calendar = Calendar.getInstance()

    // Flag to intercept Back button and return to Monthly Calendar when navigated from there
    var navigatedFromMonthlyCalendar: Boolean = false

    override fun onCreate(savedInstanceState: Bundle?) {
        ThemeManager.applyTheme(this)
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        setupTabsAndViewPager()
        setupTopNavigationToolbar()
        setupBackNavigation()
        applyToolbarTheme()
    }

    override fun onResume() {
        super.onResume()
        applyToolbarTheme()
        loadDayData()
        updateWidgets()
    }

    private fun applyToolbarTheme() {
        val palette = ThemeManager.getThemePalette(this)
        val velvetMaroon = Color.parseColor("#65001F")
        val dazzlingGold = Color.parseColor("#FFD700")

        // 1. Root Activity Background
        findViewById<View>(R.id.root_main_layout)?.setBackgroundColor(palette.pageBackground)

        // 2. Pinned Top Banner (Velvet Maroon + Dazzling Gold)
        findViewById<CardView>(R.id.card_top_banner)?.setCardBackgroundColor(velvetMaroon)
        findViewById<TextView>(R.id.tv_app_title_banner)?.setTextColor(dazzlingGold)

        // 3. 7-Tool Navigation Toolbar (Transparent strip so individual Teal boxes stand out)
        findViewById<LinearLayout>(R.id.layout_nav_toolbar)?.setBackgroundColor(Color.TRANSPARENT)

        val navButtons = listOf<TextView?>(
            findViewById<TextView>(R.id.btn_action_prev),
            findViewById<TextView>(R.id.btn_action_menu),
            findViewById<TextView>(R.id.btn_action_datepicker),
            findViewById<TextView>(R.id.btn_action_today),
            findViewById<TextView>(R.id.btn_action_horai),
            findViewById<TextView>(R.id.btn_action_settings),
            findViewById<TextView>(R.id.btn_action_next)
        )
        for (btn in navButtons) {
            btn?.setTextColor(dazzlingGold)
            btn?.includeFontPadding = false
        }

        // Enlarge Horai glyph to match neighboring navigation bar icons
        findViewById<TextView>(R.id.btn_action_horai)?.setTextSize(TypedValue.COMPLEX_UNIT_SP, 23f)
    }

    private fun setupBackNavigation() {
        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                if (navigatedFromMonthlyCalendar && viewPager.currentItem == MainPagerAdapter.PAGE_PANCHANGAM) {
                    // Return to Monthly Calendar instead of exiting the app
                    navigatedFromMonthlyCalendar = false
                    viewPager.setCurrentItem(MainPagerAdapter.PAGE_MONTHLY_CALENDAR, true)
                } else if (viewPager.currentItem != MainPagerAdapter.PAGE_PANCHANGAM) {
                    // Return to Home (Index 2) from any other tab
                    navigatedFromMonthlyCalendar = false
                    viewPager.setCurrentItem(MainPagerAdapter.PAGE_PANCHANGAM, true)
                } else {
                    // Normal exit from Home
                    isEnabled = false
                    finish()
                }
            }
        })
    }

    private fun setupTabsAndViewPager() {
        viewPager = findViewById(R.id.view_pager_main)
        pagerAdapter = MainPagerAdapter(this)
        viewPager.adapter = pagerAdapter

        // Default screen on launch: Home Page (Index 2)
        viewPager.setCurrentItem(MainPagerAdapter.PAGE_PANCHANGAM, false)

        // Reset monthly navigation flag if the user manually swipes away from Home
        viewPager.registerOnPageChangeCallback(object : ViewPager2.OnPageChangeCallback() {
            override fun onPageSelected(position: Int) {
                super.onPageSelected(position)
                if (position != MainPagerAdapter.PAGE_PANCHANGAM) {
                    navigatedFromMonthlyCalendar = false
                }
            }
        })
    }

    private fun setupTopNavigationToolbar() {
        // Buttons in exact sequence:
        // 1. Prev Page (<<)
        // 2. About App (☰) -> Index 0
        // 3. Monthly Calendar (🗓️) -> Index 1
        // 4. Home / Day Panchang (🏠) -> Index 2
        // 5. Gowri & Horai (☸) -> Index 3
        // 6. Settings (⚙) -> Index 4
        // 7. Next Page (>>)
        val btnPrev = findViewById<TextView>(R.id.btn_action_prev)
        val btnMenu = findViewById<TextView>(R.id.btn_action_menu)
        val btnCalendar = findViewById<TextView>(R.id.btn_action_datepicker)
        val btnHome = findViewById<TextView>(R.id.btn_action_today)
        val btnGowriHorai = findViewById<TextView>(R.id.btn_action_horai)
        val btnSettings = findViewById<TextView>(R.id.btn_action_settings)
        val btnNext = findViewById<TextView>(R.id.btn_action_next)

        // 1. Previous Page (<<)
        btnPrev?.setOnClickListener {
            val current = viewPager.currentItem
            if (current > 0) {
                viewPager.setCurrentItem(current - 1, true)
            }
        }

        // 2. About App Page (☰) -> Index 0
        btnMenu?.setOnClickListener {
            viewPager.setCurrentItem(MainPagerAdapter.PAGE_ABOUT, true)
        }

        // 3. Monthly Calendar (🗓️) -> Index 1
        btnCalendar?.setOnClickListener {
            viewPager.setCurrentItem(MainPagerAdapter.PAGE_MONTHLY_CALENDAR, true)
        }

        // Long press on 🗓️ allows direct native date picking
        btnCalendar?.setOnLongClickListener {
            val datePicker = DatePickerDialog(
                this,
                { _, year, month, dayOfMonth ->
                    selectedCalendar.set(year, month, dayOfMonth, 12, 0, 0)
                    selectedCalendar.set(Calendar.MILLISECOND, 0)
                    loadDayData()
                },
                selectedCalendar.get(Calendar.YEAR),
                selectedCalendar.get(Calendar.MONTH),
                selectedCalendar.get(Calendar.DAY_OF_MONTH)
            )
            datePicker.show()
            true
        }

        // 4. Home Page (🏠) -> Index 2 (Day Panchang)
        btnHome?.setOnClickListener {
            navigatedFromMonthlyCalendar = false
            selectedCalendar.time = Calendar.getInstance().time
            loadDayData()
            updateWidgets()
            viewPager.setCurrentItem(MainPagerAdapter.PAGE_PANCHANGAM, true)
        }

        // 5. Gowri & Horai Integrated Page (☸) -> Index 3
        btnGowriHorai?.setOnClickListener {
            viewPager.setCurrentItem(MainPagerAdapter.PAGE_GOWRI_HORAI, true)
        }

        // 6. Settings Page (⚙) -> Index 4
        btnSettings?.setOnClickListener {
            viewPager.setCurrentItem(MainPagerAdapter.PAGE_SETTINGS, true)
        }

        // 7. Next Page (>>)
        btnNext?.setOnClickListener {
            val current = viewPager.currentItem
            if (current < MainPagerAdapter.TOTAL_PAGES - 1) {
                viewPager.setCurrentItem(current + 1, true)
            }
        }
    }

    fun loadDayData() {
        pagerAdapter.updateSelectedDate(selectedCalendar)
    }

    fun updateSelectedDate(cal: Calendar) {
        selectedCalendar.time = cal.time
        loadDayData()
        updateWidgets()
    }

    fun syncSelectedDate(cal: Calendar) {
        updateSelectedDate(cal)
    }

    private fun updateWidgets() {
        val appWidgetManager = AppWidgetManager.getInstance(this)

        val ids2x1 = appWidgetManager.getAppWidgetIds(ComponentName(this, WidgetProvider2x1::class.java))
        if (ids2x1.isNotEmpty()) {
            WidgetUpdateHelper.update2x1(this, appWidgetManager, ids2x1)
        }

        val ids4x1 = appWidgetManager.getAppWidgetIds(ComponentName(this, WidgetProvider4x1::class.java))
        if (ids4x1.isNotEmpty()) {
            WidgetUpdateHelper.update4x1(this, appWidgetManager, ids4x1)
        }

        val ids4x2 = appWidgetManager.getAppWidgetIds(ComponentName(this, WidgetProvider4x2::class.java))
        if (ids4x2.isNotEmpty()) {
            WidgetUpdateHelper.update4x2(this, appWidgetManager, ids4x2)
        }

        val ids4x4 = appWidgetManager.getAppWidgetIds(ComponentName(this, WidgetProvider4x4::class.java))
        if (ids4x4.isNotEmpty()) {
            WidgetUpdateHelper.update4x4(this, appWidgetManager, ids4x4)
        }
    }
}
