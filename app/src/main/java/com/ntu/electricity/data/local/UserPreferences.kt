package com.ntu.electricity.data.local

import android.content.Context
import android.content.SharedPreferences
import androidx.core.content.edit
import com.ntu.electricity.data.model.Dormitory

class UserPreferences internal constructor(
    private val prefs: SharedPreferences
) {
    constructor(context: Context) : this(context.getSharedPreferences("ntu_ecocheck_config", Context.MODE_PRIVATE))

    var dormitory: Dormitory
        get() = Dormitory(
            prefs.getString("campus", "").orEmpty(),
            prefs.getString("building", "").orEmpty(),
            prefs.getString("room", "").orEmpty()
        )
        set(value) {
            prefs.edit {
                putString("campus", value.campus)
                putString("building", value.building)
                putString("room", value.room)
            }
        }
}
