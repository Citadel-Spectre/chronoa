package app.chronoa

import android.Manifest
import android.app.Activity
import android.app.AlertDialog
import android.app.NotificationManager
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.media.RingtoneManager
import java.util.Calendar
import android.media.AudioManager
import android.graphics.Color
import android.view.inputmethod.EditorInfo
import android.widget.EditText
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.view.View
import android.view.Gravity
import android.view.ViewGroup
import android.widget.BaseAdapter
import android.widget.Button
import android.widget.CheckBox
import android.widget.FrameLayout
import android.widget.ImageButton
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ListView
import android.widget.NumberPicker
import android.widget.Switch
import android.widget.TextView
import android.widget.Toast
import java.util.Locale

class MainActivity : Activity() {
    override fun attachBaseContext(base: android.content.Context) = super.attachBaseContext(Lang.wrap(base))

    private lateinit var tabAlarm: TextView
    private lateinit var tabStopwatch: TextView
    private lateinit var stopwatch: StopwatchPane
    private lateinit var stopwatchPane: View
    private lateinit var tabTimer: TextView
    private lateinit var alarmPane: View
    private lateinit var timerPane: View
    private lateinit var banner: TextView
    private lateinit var timerInput: TextView
    private lateinit var timerKeypad: Keypad
    private lateinit var pickers: View
    private lateinit var timerText: TextView
    private lateinit var startButton: Button
    private lateinit var resetButton: Button

    private val adapter = AlarmAdapter()
    private val handler = Handler(Looper.getMainLooper())
    private var bannerAction: (() -> Unit)? = null

    private val tick = object : Runnable {
        override fun run() {
            updateTimer()
            // Keeps going while visible, so Pause/Reset from the notification show up here too.
            handler.postDelayed(this, 250)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)
        Ringer.ensureChannel(this)

        tabAlarm = findViewById(R.id.tab_alarm)
        tabStopwatch = findViewById(R.id.tab_stopwatch)
        stopwatchPane = findViewById(R.id.stopwatch_pane)
        stopwatch = StopwatchPane(this)
        findViewById<android.widget.FrameLayout>(R.id.stopwatch_pane).addView(stopwatch)
        tabTimer = findViewById(R.id.tab_timer)
        alarmPane = findViewById(R.id.alarm_pane)
        timerPane = findViewById(R.id.timer_pane)
        banner = findViewById(R.id.banner)
        timerInput = findViewById(R.id.timer_input)
        pickers = findViewById(R.id.pickers)
        timerText = findViewById(R.id.timer_text)
        startButton = findViewById(R.id.start)
        resetButton = findViewById(R.id.reset)

        tabAlarm.setOnClickListener { showTab(0) }
        tabTimer.setOnClickListener { showTab(1) }
        tabStopwatch.setOnClickListener { showTab(TAB_STOPWATCH) }
        banner.setOnClickListener { bannerAction?.invoke() }

        val list = findViewById<ListView>(R.id.alarm_list)
        list.adapter = adapter
        list.emptyView = findViewById(R.id.empty)
        list.setOnDragListener { _, e -> dragAlarm(list, e) }
        findViewById<View>(R.id.add_alarm).setOnClickListener { pickTime(null) }
        findViewById<ImageButton>(R.id.info).setOnClickListener {
            Store.setShowHints(this, !Store.showHints(this))
            showHints()
        }
        themeShown = Store.theme(this)
        langShown = Store.language(this)
        findViewById<View>(R.id.glow_line).setBackgroundColor((Theme.glow(this) and 0x00FFFFFF) or 0x55000000)
        findViewById<ImageButton>(R.id.settings).imageTintList = android.content.res.ColorStateList.valueOf(Theme.core(this))
        findViewById<View>(R.id.settings).setOnClickListener {
            startActivity(Intent(this, SettingsActivity::class.java))
        }

        timerKeypad = Keypad(this, 6) { digits ->
            timerInput.text = Keypad.format(Keypad.split(digits, 6))
            timerInput.alpha = if (digits.isEmpty()) 0.4f else 1f
            updateTimer()
        }
        findViewById<FrameLayout>(R.id.timer_keypad).addView(timerKeypad)
        // The timer always opens at 00:00:00.
        timerKeypad.digits = ""
        startButton.setOnClickListener { startOrPause() }
        resetButton.setOnClickListener { resetTimer() }

        showTab(intent.getIntExtra(Timer.EXTRA_TAB, Store.tab(this)))
        Controls.symbol(findViewById(R.id.add_alarm), Symbols.PLUS)
        Controls.button(startButton)
        Controls.button(resetButton)
        Glow.apply(findViewById<View>(android.R.id.content))

        if (Build.VERSION.SDK_INT >= 33 &&
            checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), 1)
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        if (intent.hasExtra(Timer.EXTRA_TAB)) showTab(intent.getIntExtra(Timer.EXTRA_TAB, 1))
    }

    /** The theme this screen was drawn in; a new one picked in settings redraws it. */
    private var themeShown = 0
    private var langShown = ""

    override fun onResume() {
        super.onResume()
        if (Store.theme(this) != themeShown || Store.language(this) != langShown) {
            recreate()
            return
        }
        refreshAlarms()
        updateBanner()
        handler.removeCallbacks(tick)
        handler.post(tick)
        if (Store.tab(this) == TAB_STOPWATCH) stopwatch.resume()
    }

    override fun onPause() {
        stopwatch.pause()
        handler.removeCallbacks(tick)
        super.onPause()
    }

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) {
        updateBanner()
    }

    // Tabs: 0 alarm, 1 timer (as the notifications ask for them), 2 stopwatch.
    private fun showTab(tab: Int) {
        if (entryOpen()) closeEntry()
        Store.setTab(this, tab)
        alarmPane.visibility = if (tab == 0) View.VISIBLE else View.GONE
        timerPane.visibility = if (tab == 1) View.VISIBLE else View.GONE
        stopwatchPane.visibility = if (tab == TAB_STOPWATCH) View.VISIBLE else View.GONE
        tabAlarm.alpha = if (tab == 0) 1f else 0.45f
        tabTimer.alpha = if (tab == 1) 1f else 0.45f
        tabStopwatch.alpha = if (tab == TAB_STOPWATCH) 1f else 0.45f
        if (tab == TAB_STOPWATCH) stopwatch.resume() else stopwatch.pause()
        showHints()
    }

    /**
     * The explanations on the alarm tab and in the alarm editor, shown or hidden by the (i)
     * button (the same switch as in settings), which is lit while they're shown.
     */
    private fun showHints() {
        val on = Store.showHints(this)
        fun walk(v: View) {
            if (v.tag == "hint") v.visibility = if (on) View.VISIBLE else View.GONE
            if (v is ViewGroup) for (i in 0 until v.childCount) walk(v.getChildAt(i))
        }
        walk(alarmPane)
        walk(alarmEntry)
        findViewById<ImageButton>(R.id.info).apply {
            visibility = if (Store.tab(this@MainActivity) == 0) View.VISIBLE else View.INVISIBLE
            imageTintList = android.content.res.ColorStateList.valueOf(Theme.core(this@MainActivity))
            alpha = if (on) 1f else 0.5f
        }
    }

    companion object {
        private const val TAB_STOPWATCH = 2
        /** A space as wide as a digit, so the colon stays put while typing. */
        private const val FIGURE_SPACE = '\u2007'
        private const val REQ_TONE = 1
        /** Greyed-out day letters. */
    }

    // Alarms

    private fun refreshAlarms() {
        adapter.items = Store.alarms(this)
        adapter.notifyDataSetChanged()
    }

    /**
     * Setting an alarm's time, laid out like the Timer tab: a big HH:MM display, the keypad, and
     * Reset / Cancel / Save buttons. It takes the place of the alarm list until it's closed.
     */
    private fun pickTime(existing: Alarm?) {
        val dp = resources.displayMetrics.density
        val display = TextView(this).apply {
            gravity = Gravity.CENTER
            textSize = 56f
            fontFeatureSettings = "tnum"
        }
        val label = EditText(this).apply {
            setHint(R.string.label_hint)
            setText(existing?.label.orEmpty())
            gravity = Gravity.CENTER
            textSize = 20f
            // Capital first letter, one line.
            inputType = android.text.InputType.TYPE_CLASS_TEXT or android.text.InputType.TYPE_TEXT_FLAG_CAP_SENTENCES
            isSingleLine = true
            imeOptions = EditorInfo.IME_ACTION_DONE
            val core = Theme.core(this@MainActivity)
            setHintTextColor(Color.argb(110, Color.red(core), Color.green(core), Color.blue(core)))
            backgroundTintList = android.content.res.ColorStateList.valueOf(Theme.glow(this@MainActivity))
        }
        entryTone = existing?.tone.orEmpty()
        // A square key with a note on it; the chosen sound's name shows when picked.
        val sound = Button(this).apply {
            Controls.symbol(this, Symbols.NOTE)
            setOnClickListener { pickEntryTone() }
        }
        // The days it rings on: tap a letter to light it up.
        var days = existing?.days ?: 0
        lateinit var letters: LinearLayout
        letters = dayLetters(28f) { i ->
            days = days xor (1 shl i)
            showDays(letters, days, true)
        }
        // ▶✕ deletes it once done, ∞ repeats it every week; one or the other, or neither.
        val deleteKey = Button(this).apply { contentDescription = getString(R.string.delete_after) }
        val foreverKey = Button(this).apply { contentDescription = getString(R.string.repeat_forever) }
        Controls.toggle(deleteKey, Symbols.DELETE)
        Controls.toggle(foreverKey, Symbols.FOREVER)
        deleteKey.isSelected = existing?.deleteAfter == true
        foreverKey.isSelected = existing?.forever == true
        deleteKey.setOnClickListener {
            deleteKey.isSelected = !deleteKey.isSelected
            if (deleteKey.isSelected) foreverKey.isSelected = false
        }
        foreverKey.setOnClickListener {
            foreverKey.isSelected = !foreverKey.isSelected
            if (foreverKey.isSelected) deleteKey.isSelected = false
        }
        entrySound = sound
        updateEntrySound()
        val reset = Button(this).apply { setText(R.string.reset) }
        val cancel = Button(this).apply { setText(R.string.cancel) }
        val ok = Button(this).apply { setText(R.string.save) }
        listOf(reset, cancel, ok).forEach(Controls::button)

        // Until something is typed, an existing alarm keeps its time and a new one can't be saved.
        var entered: List<Int>? = null
        val keypad = Keypad(this, 4, keepZeros = true) { digits ->
            // A time of day is typed left to right, as it's read: 0 7 3 0 is 07:30, and it's
            // complete at four digits. A new alarm starts as just the colon. Editing shows the
            // alarm's current time, faded, until typing.
            val full = digits.padEnd(4, '0')
            val h = full.take(2).toInt()
            val m = full.drop(2).toInt()
            val complete = digits.length == 4 && h <= 23 && m <= 59
            entered = if (complete) listOf(h, m) else null
            display.text = when {
                digits.isEmpty() && existing != null -> formatTime(existing.hour, existing.minute)
                else -> digits.padEnd(4, FIGURE_SPACE).let { "${it.take(2)}:${it.drop(2)}" }
            }
            display.alpha = if (digits.isEmpty() && existing != null) 0.4f else 1f
            ok.isEnabled = if (digits.isEmpty()) existing != null else complete
            reset.isEnabled = digits.isNotEmpty()
        }
        keypad.setPadding((32 * dp).toInt(), 0, (32 * dp).toInt(), 0)
        reset.setOnClickListener { keypad.digits = "" }
        cancel.setOnClickListener { closeEntry() }
        ok.setOnClickListener {
            val (h, m) = entered ?: listOf(existing!!.hour, existing.minute)
            val base = existing ?: Alarm(Store.newAlarmId(this), h, m, true)
            closeEntry()
            val forever = foreverKey.isSelected
            // A new time means any skip set for the old one no longer applies, and the count
            // of days done starts over. ∞ with no days picked means every day.
            save(
                base.copy(
                    hour = h, minute = m, enabled = true, label = label.text.toString().trim(), skip = 0,
                    days = if (forever && days == 0) Alarm.EVERY_DAY else days,
                    deleteAfter = deleteKey.isSelected, forever = forever, rung = 0, tone = entryTone,
                ),
            )
        }

        val buttons = LinearLayout(this).apply {
            gravity = Gravity.CENTER
            setPadding((16 * dp).toInt(), 0, (16 * dp).toInt(), 0)
            for (b in listOf(reset, cancel, ok)) {
                addView(b, LinearLayout.LayoutParams(0, (64 * dp).toInt(), 1f).apply {
                    marginStart = (4 * dp).toInt()
                    marginEnd = (4 * dp).toInt()
                })
            }
        }
        val title = TextView(this).apply {
            setText(if (existing == null) R.string.new_alarm else R.string.edit_alarm)
            textSize = 20f
            gravity = Gravity.CENTER
        }
        val content = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            fun full() = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT)
            addView(title, full().apply { bottomMargin = (8 * dp).toInt() })
            addView(label, full().apply {
                marginStart = (48 * dp).toInt()
                marginEnd = (48 * dp).toInt()
                bottomMargin = (8 * dp).toInt()
            })
            addView(display, full())
            addView(letters, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, (48 * dp).toInt()).apply {
                marginStart = (40 * dp).toInt()
                marginEnd = (40 * dp).toInt()
                bottomMargin = (8 * dp).toInt()
            })
            addView(keypad, full())
            addView(buttons, full().apply { topMargin = (8 * dp).toInt() })
            addView(TextView(this@MainActivity).apply {
                setText(R.string.alarm_edit_hint)
                textSize = 12f
                alpha = 0.6f
                tag = "hint"
                setPadding((16 * dp).toInt(), (10 * dp).toInt(), (16 * dp).toInt(), 0)
                Glow.style(this)
            }, full())
        }
        // ▶✕ and ∞ bottom left, the sound key bottom right.
        val bottom = LinearLayout(this).apply {
            gravity = Gravity.CENTER_VERTICAL
            setPadding((16 * dp).toInt(), 0, (16 * dp).toInt(), (12 * dp).toInt())
            fun key() = LinearLayout.LayoutParams((64 * dp).toInt(), (64 * dp).toInt())
            addView(deleteKey, key())
            addView(foreverKey, key().apply { marginStart = (8 * dp).toInt() })
            addView(View(this@MainActivity), LinearLayout.LayoutParams(0, 1, 1f))
            addView(sound, key())
        }
        val page = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            addView(content, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f))
            addView(bottom, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT))
        }
        keypad.digits = ""
        Glow.apply(page)
        showDays(letters, days, true)
        content.isFocusableInTouchMode = true
        content.requestFocus()
        alarmEntry.removeAllViews()
        alarmEntry.addView(page)
        showHints()
        alarmEntry.visibility = View.VISIBLE
        alarmPane.visibility = View.GONE
    }

    // The sound picked on the alarm entry screen ("" = the one in settings).
    private var entryTone = ""
    private var entrySound: Button? = null

    private fun updateEntrySound() {
        val name = entryTone.takeIf { it.isNotEmpty() }?.let {
            RingtoneManager.getRingtone(this, Uri.parse(it))?.getTitle(this)
        } ?: getString(R.string.default_tone)
        entrySound?.contentDescription = getString(R.string.sound_button, name)
    }

    /** Android's sound picker; "Default" means the alarm sound from settings. */
    @Suppress("DEPRECATION")
    private fun pickEntryTone() {
        val i = Intent(RingtoneManager.ACTION_RINGTONE_PICKER)
            .putExtra(RingtoneManager.EXTRA_RINGTONE_TYPE, RingtoneManager.TYPE_ALARM)
            .putExtra(RingtoneManager.EXTRA_RINGTONE_SHOW_DEFAULT, true)
            .putExtra(RingtoneManager.EXTRA_RINGTONE_SHOW_SILENT, false)
            .putExtra(RingtoneManager.EXTRA_RINGTONE_DEFAULT_URI, Settings.System.DEFAULT_ALARM_ALERT_URI)
            .putExtra(
                RingtoneManager.EXTRA_RINGTONE_EXISTING_URI,
                entryTone.takeIf { it.isNotEmpty() }?.let(Uri::parse) ?: Settings.System.DEFAULT_ALARM_ALERT_URI,
            )
        startActivityForResult(i, REQ_TONE)
    }

    @Deprecated("Deprecated in Java")
    @Suppress("DEPRECATION")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode != REQ_TONE || resultCode != RESULT_OK) return
        val picked = data?.getParcelableExtra<Uri>(RingtoneManager.EXTRA_RINGTONE_PICKED_URI)
        entryTone = picked?.takeIf { it != Settings.System.DEFAULT_ALARM_ALERT_URI }?.toString().orEmpty()
        updateEntrySound()
        entrySound?.let { Toast.makeText(this, it.contentDescription, Toast.LENGTH_SHORT).show() }
    }

    private val alarmEntry get() = findViewById<FrameLayout>(R.id.alarm_entry)

    private fun entryOpen() = alarmEntry.visibility == View.VISIBLE

    private fun closeEntry() {
        alarmEntry.removeAllViews()
        alarmEntry.visibility = View.GONE
        if (Store.tab(this) == 0) alarmPane.visibility = View.VISIBLE
    }

    @Deprecated("Deprecated in Java")
    override fun onBackPressed() {
        if (entryOpen()) closeEntry() else super.onBackPressed()
    }

    private fun save(a: Alarm, announce: Boolean = true) {
        Store.putAlarm(this, a)
        Scheduler.schedule(this, a)
        if (a.enabled && alarmVolumeOff()) {
            Toast.makeText(this, R.string.volume_off_warning, Toast.LENGTH_LONG).show()
        }
        if (a.enabled && announce) {
            val mins = ((Scheduler.nextTrigger(a) - System.currentTimeMillis() + 59_999) / 60_000).toInt()
            val text = if (mins >= 60) {
                getString(R.string.alarm_in_hours, mins / 60, mins % 60)
            } else {
                getString(R.string.alarm_in_minutes, mins)
            }
            Toast.makeText(this, text, Toast.LENGTH_SHORT).show()
        }
        refreshAlarms()
        updateBanner()
    }

    /** Seven day letters, Monday first, each tappable when [onTap] is given. */
    private fun dayLetters(sizeSp: Float, onTap: ((Int) -> Unit)?) = LinearLayout(this).apply {
        gravity = Gravity.CENTER
        val names = getString(R.string.day_letters)
        for (i in 0..6) {
            addView(TextView(this@MainActivity).apply {
                text = names[i].toString()
                textSize = sizeSp
                gravity = Gravity.CENTER
                includeFontPadding = false
                if (onTap != null) {
                    setOnClickListener { onTap(i) }
                    background = getDrawable(android.R.drawable.list_selector_background)
                }
            }, if (onTap != null) LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, 1f)
            else LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
                marginEnd = (resources.displayMetrics.density).toInt()
            })
        }
    }

    /** Lights the letters of the days in [days]; the rest are muted. */
    private fun showDays(row: LinearLayout, days: Int, on: Boolean) {
        for (i in 0..6) {
            val t = row.getChildAt(i) as TextView
            if (on && days and (1 shl i) != 0) {
                Glow.style(t)
            } else {
                t.setTextColor(Glow.muted(Theme.core(this)))
                t.setShadowLayer(0f, 0f, 0f, 0)
            }
        }
    }

    private fun alarmVolumeOff(): Boolean {
        val am = getSystemService(Context.AUDIO_SERVICE) as AudioManager
        return am.getStreamVolume(AudioManager.STREAM_ALARM) == 0
    }

    private fun raiseAlarmVolume() {
        val am = getSystemService(Context.AUDIO_SERVICE) as AudioManager
        val max = am.getStreamMaxVolume(AudioManager.STREAM_ALARM)
        try {
            am.setStreamVolume(AudioManager.STREAM_ALARM, (max * 3 + 3) / 4, AudioManager.FLAG_SHOW_UI)
            Toast.makeText(this, R.string.volume_raised, Toast.LENGTH_SHORT).show()
        } catch (e: SecurityException) {
            // Do Not Disturb can forbid it: show the volume panel instead.
            am.adjustStreamVolume(AudioManager.STREAM_ALARM, AudioManager.ADJUST_SAME, AudioManager.FLAG_SHOW_UI)
        }
        updateBanner()
    }

    private fun confirmDelete(a: Alarm) {
        AlertDialog.Builder(this)
            .setMessage(R.string.delete_alarm)
            .setPositiveButton(R.string.delete) { _, _ ->
                Store.removeAlarm(this, a.id)
                Scheduler.cancel(this, a.id)
                refreshAlarms()
            }
            .setNegativeButton(R.string.cancel, null)
            .show()
            .also { Glow.apply(it) }
    }

    // Dragging alarms into order

    /** The alarm being dragged, or 0. */
    private var dragging = 0
    private var dragFrom = 0

    private fun startDrag(row: View, a: Alarm) {
        dragging = a.id
        dragFrom = adapter.items.indexOfFirst { it.id == a.id }
        val shadow = View.DragShadowBuilder(row)
        val started = if (android.os.Build.VERSION.SDK_INT >= 24) {
            row.startDragAndDrop(null, shadow, a.id, 0)
        } else {
            @Suppress("DEPRECATION")
            row.startDrag(null, shadow, a.id, 0)
        }
        if (!started) {
            dragging = 0
            confirmDelete(a)
            return
        }
        row.performHapticFeedback(android.view.HapticFeedbackConstants.LONG_PRESS)
        adapter.notifyDataSetChanged()
    }

    /** Moves the dragged alarm to the row under the finger as it goes, then saves the order. */
    private fun dragAlarm(list: ListView, e: android.view.DragEvent): Boolean {
        if (dragging == 0) return false
        when (e.action) {
            android.view.DragEvent.ACTION_DRAG_LOCATION -> {
                val to = list.pointToPosition(e.x.toInt(), e.y.toInt())
                val from = adapter.items.indexOfFirst { it.id == dragging }
                if (to != ListView.INVALID_POSITION && to != from && from >= 0) {
                    adapter.items = adapter.items.toMutableList().apply { add(to, removeAt(from)) }
                    adapter.notifyDataSetChanged()
                }
                // Near the top or bottom edge, scroll to reach alarms out of sight.
                val edge = 64 * resources.displayMetrics.density
                when {
                    e.y < edge -> list.smoothScrollBy(-(edge - e.y).toInt(), 50)
                    e.y > list.height - edge -> list.smoothScrollBy((e.y - list.height + edge).toInt(), 50)
                }
            }
            android.view.DragEvent.ACTION_DRAG_ENDED -> {
                val id = dragging
                dragging = 0
                val to = adapter.items.indexOfFirst { it.id == id }
                if (to == dragFrom) {
                    adapter.notifyDataSetChanged()
                    adapter.items.firstOrNull { it.id == id }?.let { confirmDelete(it) }
                } else {
                    Store.orderAlarms(this, adapter.items.map { it.id })
                    refreshAlarms()
                }
            }
        }
        return true
    }

    private fun formatTime(hour: Int, minute: Int) = Keypad.format(listOf(hour, minute))

    private inner class AlarmAdapter : BaseAdapter() {
        var items: List<Alarm> = emptyList()

        override fun getCount() = items.size
        override fun getItem(position: Int) = items[position]
        override fun getItemId(position: Int) = items[position].id.toLong()

        override fun getView(position: Int, convertView: View?, parent: ViewGroup): View {
            val v = convertView ?: layoutInflater.inflate(R.layout.item_alarm, parent, false).also {
                Controls.light(it.findViewById(R.id.enabled))
                it.findViewById<LinearLayout>(R.id.days).addView(dayLetters(15f, null))
                Glow.apply(it)
                val line = Theme.core(this@MainActivity)
                it.findViewById<View>(R.id.line_top).setBackgroundColor(line)
                it.findViewById<View>(R.id.line_bottom).setBackgroundColor(line)
            }
            val a = items[position]
            val fade = if (a.enabled) 1f else 0.4f
            v.findViewById<TextView>(R.id.time).apply {
                text = formatTime(a.hour, a.minute)
                alpha = fade
            }
            v.findViewById<TextView>(R.id.label).apply {
                text = a.label
                visibility = if (a.label.isEmpty()) View.GONE else View.VISIBLE
                alpha = fade
            }
            // ∞ or ▶✕ above the days; neither for an alarm that just turns itself off.
            v.findViewById<ImageView>(R.id.mode).apply {
                val symbol = when {
                    a.forever -> Symbols.FOREVER
                    a.deleteAfter -> Symbols.DELETE
                    else -> null
                }
                visibility = if (symbol == null) View.INVISIBLE else View.VISIBLE
                if (symbol != null && tag != symbol) {
                    setImageDrawable(SymbolIcon(this@MainActivity, symbol))
                    tag = symbol
                }
                alpha = fade
            }
            val days = v.findViewById<LinearLayout>(R.id.days)
            showDays(days.getChildAt(0) as LinearLayout, a.days, true)
            days.alpha = fade
            // Only one line between two alarms: the first one also gets one on top.
            v.findViewById<View>(R.id.line_top).visibility = if (position == 0) View.VISIBLE else View.GONE
            v.setOnClickListener { pickTime(a) }
            // Long-press picks the alarm up to drag it; let go without moving it to delete it.
            v.setOnLongClickListener { startDrag(v, a); true }
            v.alpha = if (a.id == dragging) 0f else 1f

            // Clear listeners before setting state so recycled rows don't fire for the wrong alarm.
            val enabled = v.findViewById<CheckBox>(R.id.enabled)
            enabled.setOnCheckedChangeListener(null)
            enabled.isChecked = a.enabled
            // Turned back on, it starts its days over.
            enabled.setOnCheckedChangeListener { _, checked -> save(a.copy(enabled = checked, rung = if (checked) 0 else a.rung)) }
            return v
        }
    }

    // Timer

    // Fields over 59 just add up, so 00:90:00 is an hour and a half.
    private fun pickerMs(): Long {
        val (h, m, s) = Keypad.split(timerKeypad.digits, 6)
        return ((h * 60L + m) * 60 + s) * 1000
    }

    private fun startOrPause() {
        when {
            Store.timerEnd(this) > 0 -> Timer.pause(this)
            Store.timerLeft(this) > 0 -> Timer.resume(this)
            else -> {
                val ms = pickerMs()
                if (ms <= 0) return
                Store.setTimerLast(this, ms)
                Timer.start(this, ms)
            }
        }
        handler.removeCallbacks(tick)
        handler.post(tick)
    }

    /** Stops any running or paused timer and clears the entry back to 00:00:00. */
    private fun resetTimer() {
        Timer.reset(this)
        timerKeypad.digits = ""
        updateTimer()
    }

    private fun updateTimer() {
        val end = Store.timerEnd(this)
        val left = Store.timerLeft(this)
        val idle = end == 0L && left == 0L
        pickers.visibility = if (idle) View.VISIBLE else View.GONE
        timerText.visibility = if (idle) View.GONE else View.VISIBLE
        if (!idle) timerText.text = formatDuration(if (end > 0) end - System.currentTimeMillis() else left)
        startButton.setText(
            when {
                end > 0 -> R.string.pause
                left > 0 -> R.string.resume
                else -> R.string.start
            }
        )
        // Both light up as soon as any time is entered, even before it's started.
        resetButton.isEnabled = !idle || pickerMs() > 0
        startButton.isEnabled = !idle || pickerMs() > 0
    }

    private fun formatDuration(ms: Long): String {
        val s = (maxOf(ms, 0) + 999) / 1000
        val h = s / 3600
        val m = s % 3600 / 60
        val sec = s % 60
        return if (h > 0) {
            String.format(Locale.getDefault(), "%d:%02d:%02d", h, m, sec)
        } else {
            String.format(Locale.getDefault(), "%d:%02d", m, sec)
        }
    }

    // Permissions an alarm clock depends on

    private fun updateBanner() {
        val pkg = Uri.parse("package:$packageName")
        val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        val notificationsAllowed = Ringer.canRing(this) && (
            Build.VERSION.SDK_INT < 33 ||
                checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED
            )
        val (text, action) = when {
            !notificationsAllowed -> R.string.fix_notifications to notificationSettings(pkg)
            !Scheduler.canExact(this) ->
                R.string.fix_exact to Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM, pkg)
            Build.VERSION.SDK_INT >= 34 && !nm.canUseFullScreenIntent() ->
                R.string.fix_fullscreen to Intent(Settings.ACTION_MANAGE_APP_USE_FULL_SCREEN_INTENT, pkg)
            !Ringer.canTakeOver(this) ->
                R.string.fix_overlay to Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, pkg)
            else -> 0 to null
        }
        bannerAction = action?.let { i -> { openSettings(i) } }
        if (action == null && Store.alarms(this).any { it.enabled } && alarmVolumeOff()) {
            bannerAction = ::raiseAlarmVolume
            banner.visibility = View.VISIBLE
            banner.setText(R.string.fix_volume)
            return
        }
        banner.visibility = if (action == null) View.GONE else View.VISIBLE
        if (action != null) banner.setText(text)
    }

    private fun notificationSettings(pkg: Uri) = if (Build.VERSION.SDK_INT >= 26) {
        Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, packageName)
    } else {
        Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, pkg)
    }

    private fun openSettings(intent: Intent) {
        try {
            startActivity(intent)
        } catch (e: ActivityNotFoundException) {
            startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:$packageName")))
        }
    }
}
