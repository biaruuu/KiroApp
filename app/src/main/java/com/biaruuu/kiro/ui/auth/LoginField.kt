package com.biaruuu.kiro.ui.auth

import android.text.InputType
import android.text.method.PasswordTransformationMethod
import android.view.View
import android.view.inputmethod.EditorInfo
import android.widget.EditText
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.Canvas
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.res.painterResource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.res.ResourcesCompat
import androidx.core.widget.doAfterTextChanged
import com.biaruuu.kiro.R
import com.biaruuu.kiro.ui.i18n.I18n
import com.biaruuu.kiro.ui.i18n.Text
import com.biaruuu.kiro.ui.theme.CrBody
import com.biaruuu.kiro.ui.theme.KiroBlue

/** Native editable controls give Android password managers stable autofill hints.
 * The password never participates in view hierarchy state saving. */
@Composable
internal fun LoginField(
    label: String, value: String, change: (String) -> Unit, enabled: Boolean,
    password: Boolean, register: Boolean, last: Boolean, submit: () -> Unit,
) {
    var visible by remember { mutableStateOf(false) }
    var focused by remember { mutableStateOf(false) }
    val latestChange by rememberUpdatedState(change)
    val latestSubmit by rememberUpdatedState(submit)
    val translated = I18n.tr(label)
    val accent by animateColorAsState(if (focused) KiroBlue else Color(0xFF34353C), tween(170), label = "focus")
    val shape = RoundedCornerShape(12.dp)
    Column(Modifier.fillMaxWidth().clip(shape).background(Color(0xFF1A1B1F)).border(1.5.dp, accent, shape)) {
        Row(Modifier.fillMaxWidth().heightIn(min = 58.dp).padding(start = 16.dp),
            verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f).padding(vertical = 5.dp)) {
                if (value.isNotEmpty() || focused) {
                    Text(label, fontFamily = CrBody, fontSize = 12.sp, lineHeight = 16.sp, color = if (focused) KiroBlue else Color(0xFFB9BBC1))
                }
                AndroidView(
                    modifier = Modifier.fillMaxWidth().heightIn(min = 26.dp),
                    factory = { context ->
                        EditText(context).apply {
                            isSaveEnabled = false
                            background = null
                            setPadding(0, 0, 0, 0)
                            minHeight = 0
                            minimumHeight = 0
                            setSingleLine(true)
                            inputType = InputType.TYPE_CLASS_TEXT or if (password)
                                InputType.TYPE_TEXT_VARIATION_PASSWORD else InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS
                            typeface = ResourcesCompat.getFont(context, R.font.dm_sans)
                            setTextColor(android.graphics.Color.WHITE)
                            setHintTextColor(0xFFB9BBC1.toInt())
                            textSize = 16f
                            importantForAutofill = View.IMPORTANT_FOR_AUTOFILL_YES
                            setAutofillHints(when {
                                password && register -> "newPassword"
                                password -> View.AUTOFILL_HINT_PASSWORD
                                register -> "newUsername"
                                else -> View.AUTOFILL_HINT_EMAIL_ADDRESS
                            })
                            imeOptions = (if (last) EditorInfo.IME_ACTION_DONE else EditorInfo.IME_ACTION_NEXT) or
                                EditorInfo.IME_FLAG_NO_EXTRACT_UI
                            setOnEditorActionListener { _, action, _ ->
                                if (action == EditorInfo.IME_ACTION_DONE) { latestSubmit(); true } else false
                            }
                            setOnFocusChangeListener { _, active -> focused = active }
                            doAfterTextChanged { latestChange(it?.toString().orEmpty()) }
                        }
                    },
                    update = { field ->
                        field.isEnabled = enabled
                        field.contentDescription = translated
                        field.hint = if (focused || value.isNotEmpty()) "" else translated
                        if (field.text.toString() != value) {
                            field.setText(value)
                            field.setSelection(value.length)
                        }
                        if (password) {
                            val method = if (visible) null else PasswordTransformationMethod.getInstance()
                            if (field.transformationMethod !== method) {
                                val cursor = field.selectionStart
                                field.transformationMethod = method
                                field.setSelection(cursor.coerceIn(0, field.length()))
                            }
                        }
                    },
                )
            }
            if (password) {
                IconButton(onClick = { visible = !visible }, enabled = enabled) {
                    Box(Modifier.size(24.dp)) {
                        Icon(painterResource(R.drawable.ic_login_eye),
                            I18n.tr(if (visible) "Hide password" else "Show password"), tint = Color.White)
                        if (visible) Canvas(Modifier.fillMaxSize()) {
                            drawLine(Color.White, Offset(3.dp.toPx(), 3.dp.toPx()),
                                Offset(21.dp.toPx(), 21.dp.toPx()), 1.8.dp.toPx())
                        }
                    }
                }
            } else Spacer(Modifier.width(16.dp))
        }
    }
}
