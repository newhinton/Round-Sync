package ca.pkay.rcloneexplorer.Activities

import android.widget.Toast


import androidx.appcompat.app.AppCompatActivity
import ca.pkay.rcloneexplorer.Database.DatabaseHandler
import androidx.cardview.widget.CardView
import android.widget.EditText
import android.widget.CheckBox
import ca.pkay.rcloneexplorer.util.ExposedChoice
import android.widget.TimePicker
import android.os.Bundle
import ca.pkay.rcloneexplorer.util.ActivityHelper
import ca.pkay.rcloneexplorer.R
import com.google.android.material.floatingactionbutton.ExtendedFloatingActionButton
import android.text.TextWatcher
import android.text.Editable
import android.text.format.DateFormat
import android.view.View
import android.widget.CompoundButton
import android.widget.ArrayAdapter
import androidx.appcompat.widget.Toolbar
import ca.pkay.rcloneexplorer.Items.Task
import ca.pkay.rcloneexplorer.Items.Trigger
import ca.pkay.rcloneexplorer.Services.TriggerService

class TriggerActivity : AppCompatActivity() {

    companion object {
        const val ID_EXTRA = "TRIGGER_EDIT_ID"
    }

    private lateinit var mTrigger: Trigger
    private lateinit var dbHandler: DatabaseHandler
    private var mTaskList: List<Task> = ArrayList()

    private lateinit var mCardInterval: CardView
    private lateinit var mCardWeekday: CardView
    private lateinit var mCardTime: CardView

    private lateinit var mTitle: EditText
    private lateinit var mEnabled: CheckBox
    private lateinit var mType: ExposedChoice
    private lateinit var mInterval: ExposedChoice

    private lateinit var mWeekdayMon: CheckBox
    private lateinit var mWeekdayTue: CheckBox
    private lateinit var mWeekdayWed: CheckBox
    private lateinit var mWeekdayThu: CheckBox
    private lateinit var mWeekdayFri: CheckBox
    private lateinit var mWeekdaySat: CheckBox
    private lateinit var mWeekdaySun: CheckBox

    private lateinit var mTargetDropdown: ExposedChoice
    private lateinit var mTimepicker: TimePicker


    override fun onCreate(savedInstanceState: Bundle?) {
        ActivityHelper.applyTheme(this)
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_trigger)
        val toolbar = findViewById<Toolbar>(R.id.toolbar)
        setSupportActionBar(toolbar)
        val actionBar = supportActionBar
        actionBar?.setDisplayHomeAsUpEnabled(true)


        mCardInterval = findViewById(R.id.intervalCard)
        mCardWeekday = findViewById(R.id.weekdaysCard)
        mCardTime = findViewById(R.id.timeCard)
        mTitle = findViewById(R.id.trigger_name_edit)
        mEnabled = findViewById(R.id.cb_is_enabled)
        mType = findViewById(R.id.triggerType)
        mInterval = findViewById(R.id.spinnerIntervals)

        mWeekdayMon = findViewById(R.id.trigger_cb_monday)
        mWeekdayTue = findViewById(R.id.trigger_cb_tuesday)
        mWeekdayWed = findViewById(R.id.trigger_cb_wednesday)
        mWeekdayThu = findViewById(R.id.trigger_cb_thursday)
        mWeekdayFri = findViewById(R.id.trigger_cb_friday)
        mWeekdaySat = findViewById(R.id.trigger_cb_saturday)
        mWeekdaySun = findViewById(R.id.trigger_cb_sunday)
        mTimepicker = findViewById(R.id.trigger_time)
        mTargetDropdown = findViewById(R.id.trigger_targets)

        dbHandler = DatabaseHandler(this)
        mTaskList = dbHandler.allTasks

        val extras = intent.extras
        val triggerId: Long
        if (extras != null) {
            triggerId = extras.getLong(ID_EXTRA)
            if (triggerId != 0L) {
                val notNullTrigger = dbHandler.getTrigger(triggerId)
                if (notNullTrigger == null) {
                    Toast.makeText(
                        this,
                        this.resources.getString(R.string.triggeractivity_trigger_not_found),
                        Toast.LENGTH_SHORT).show()
                    finish()
                    return
                }
                mTrigger = notNullTrigger!!
                setTitle(R.string.pixel_edit_trigger_title)
            } else {
                mTrigger = Trigger(Trigger.TRIGGER_ID_DOESNTEXIST)
            }
        } else {
            mTrigger = Trigger(Trigger.TRIGGER_ID_DOESNTEXIST)
        }
        
        val saveButton = findViewById<ExtendedFloatingActionButton>(R.id.saveButton)
        saveButton.setOnClickListener { saveTrigger() }
        setUpTargetsDropdown()

        // Todo: use KTX Extensions. https://stackoverflow.com/a/60409004
        mTitle.addTextChangedListener(object : TextWatcher {
            override fun afterTextChanged(s: Editable) {}
            override fun beforeTextChanged(s: CharSequence, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence, start: Int, before: Int, count: Int) {
                mTrigger.title = s.toString()
            }
        })

        mEnabled.setOnCheckedChangeListener { _: CompoundButton?, isChecked: Boolean ->
            mTrigger.isEnabled = isChecked
        }

        val initialTriggerType = mTrigger.type
        // Populate the interval choices before the type listener runs, because a type
        // change refreshes the UI and reads the interval selection.
        mInterval.setChoices(ArrayAdapter(this, android.R.layout.simple_list_item_1,
            resources.getStringArray(R.array.triggerIntervals)))
        mType.setChoices(ArrayAdapter(this, android.R.layout.simple_list_item_1,
            resources.getStringArray(R.array.triggerTypeItems)))
        mType.onChoiceChanged = { pos ->
            if (pos == Trigger.TRIGGER_TYPE_SCHEDULE) {
                mTrigger.type = Trigger.TRIGGER_TYPE_SCHEDULE
            } else {
                mTrigger.type = Trigger.TRIGGER_TYPE_INTERVAL
            }

            //update ui here, because typechanges also changes displayed items.
            updateUiFromTrigger()
        }

        //restore initial triggerstate here
        mType.selectPosition(initialTriggerType)
        mWeekdayMon.setOnCheckedChangeListener { _: CompoundButton?, isChecked: Boolean ->
            mTrigger.setEnabledAtDay(
                Trigger.TRIGGER_DAY_MON, isChecked
            )
        }
        mWeekdayTue.setOnCheckedChangeListener { _: CompoundButton?, isChecked: Boolean ->
            mTrigger.setEnabledAtDay(
                Trigger.TRIGGER_DAY_TUE, isChecked
            )
        }
        mWeekdayWed.setOnCheckedChangeListener { _: CompoundButton?, isChecked: Boolean ->
            mTrigger.setEnabledAtDay(
                Trigger.TRIGGER_DAY_WED, isChecked
            )
        }
        mWeekdayThu.setOnCheckedChangeListener { _: CompoundButton?, isChecked: Boolean ->
            mTrigger.setEnabledAtDay(
                Trigger.TRIGGER_DAY_THU, isChecked
            )
        }
        mWeekdayFri.setOnCheckedChangeListener { _: CompoundButton?, isChecked: Boolean ->
            mTrigger.setEnabledAtDay(
                Trigger.TRIGGER_DAY_FRI, isChecked
            )
        }
        mWeekdaySat.setOnCheckedChangeListener { _: CompoundButton?, isChecked: Boolean ->
            mTrigger.setEnabledAtDay(
                Trigger.TRIGGER_DAY_SAT, isChecked
            )
        }
        mWeekdaySun.setOnCheckedChangeListener { _: CompoundButton?, isChecked: Boolean ->
            mTrigger.setEnabledAtDay(
                Trigger.TRIGGER_DAY_SUN, isChecked
            )
        }
        mTimepicker.setOnTimeChangedListener { _: TimePicker?, hourOfDay: Int, minute: Int ->
            mTrigger.time = hourOfDay * 60 + minute
        }

        mInterval.onChoiceChanged = { pos ->
            when (pos) {
                0 -> mTrigger.time = 15
                1 -> mTrigger.time = 30
                3 -> mTrigger.time = 120
                2 -> mTrigger.time = 60
                else -> mTrigger.time = 60
            }
        }

        updateUiFromTrigger()
    }

    override fun onSupportNavigateUp(): Boolean {
        finish()
        return true
    }

    /**
     * Set up Task-Target Dropdown
     */
    private fun setUpTargetsDropdown() {
        val items = arrayOfNulls<String>(this.mTaskList.size)
        for (i in this.mTaskList.indices) {
            items[i] = this.mTaskList[i].title
        }
        val adapter = ArrayAdapter(this, android.R.layout.simple_list_item_1, items)
        mTargetDropdown.setChoices(adapter)
        mTargetDropdown.onChoiceChanged = { pos ->
            if (pos in mTaskList.indices) {
                mTrigger.triggerTarget = mTaskList[pos].id
            }
        }
        // A plain Spinner announced its initial position, which defaulted new triggers to the
        // first task; ExposedChoice is silent, so adopt an initial target explicitly here.
        if (mTaskList.isNotEmpty()) {
            val stored = mTaskList.indexOfFirst { it.id == mTrigger.triggerTarget }
            mTargetDropdown.selectPosition(if (stored >= 0) stored else 0)
        }
    }

    private fun updateUiFromTrigger() {
        if (DateFormat.is24HourFormat(this)) {
            mTimepicker.setIs24HourView(true)
        }
        mCardInterval.visibility = View.GONE
        mCardWeekday.visibility = View.GONE
        mCardTime.visibility = View.GONE
        mTitle.setText(mTrigger.title)
        mEnabled.isChecked = mTrigger.isEnabled

        // seconds if time is schedule, otherwise minutes (as in interval).
        val timeValue = mTrigger.time
        if (mTrigger.type == Trigger.TRIGGER_TYPE_SCHEDULE) {
            mCardWeekday.visibility = View.VISIBLE
            mCardTime.visibility = View.VISIBLE
            mWeekdayMon.isChecked = mTrigger.isEnabledAtDay(Trigger.TRIGGER_DAY_MON)
            mWeekdayTue.isChecked = mTrigger.isEnabledAtDay(Trigger.TRIGGER_DAY_TUE)
            mWeekdayWed.isChecked = mTrigger.isEnabledAtDay(Trigger.TRIGGER_DAY_WED)
            mWeekdayThu.isChecked = mTrigger.isEnabledAtDay(Trigger.TRIGGER_DAY_THU)
            mWeekdayFri.isChecked = mTrigger.isEnabledAtDay(Trigger.TRIGGER_DAY_FRI)
            mWeekdaySat.isChecked = mTrigger.isEnabledAtDay(Trigger.TRIGGER_DAY_SAT)
            mWeekdaySun.isChecked = mTrigger.isEnabledAtDay(Trigger.TRIGGER_DAY_SUN)
            mTimepicker.hour = timeValue / 60
            mTimepicker.minute = timeValue % 60
        } else {
            mCardInterval.visibility = View.VISIBLE
            when (timeValue) {
                15 -> mInterval.selectPosition(0)
                30 -> mInterval.selectPosition(1)
                120 -> mInterval.selectPosition(3)
                60 -> mInterval.selectPosition(2)
                else -> mInterval.selectPosition(2)
            }
        }

        //Todo properly populate the fields
        for (task in mTaskList) {
            if (task.id == mTrigger.triggerTarget) {
                mTargetDropdown.selectPosition(mTaskList.indexOf(task))
            }
        }
    }

    private fun checkTaskExistence(): Boolean {
        if (mTaskList.isEmpty()) {
            Toast.makeText(this, this.resources.getString(R.string.trigger_save_notasks), Toast.LENGTH_SHORT).show()
            return false
        }
        return true
    }

    private fun saveTrigger() {
        // check if title is set
        if (mTrigger.title.isBlank()) {
            Toast.makeText(this, this.resources.getString(R.string.trigger_save_notitle), Toast.LENGTH_SHORT).show()
            return
        }

        // check if target task is set
        if (!checkTaskExistence()) {
            Toast.makeText(this, this.resources.getString(R.string.trigger_save_notasks), Toast.LENGTH_SHORT).show()
            return
        }
        if (mTrigger.id == Trigger.TRIGGER_ID_DOESNTEXIST) {
            mTrigger = dbHandler.createTrigger(mTrigger)
        } else {
            dbHandler.updateTrigger(mTrigger)
        }
        TriggerService(this).queueSingleTrigger(mTrigger)
        finish()
    }
}
