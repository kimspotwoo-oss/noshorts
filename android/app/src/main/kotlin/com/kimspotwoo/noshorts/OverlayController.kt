package com.kimspotwoo.noshorts

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.Rect
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast

/**
 * 접근성 오버레이(TYPE_ACCESSIBILITY_OVERLAY)로 가림막과 경고 화면을 띄운다.
 * 접근성 서비스 컨텍스트에서 쓰면 "다른 앱 위에 표시" 권한이 따로 필요 없다.
 */
class OverlayController(private val context: Context) {
    private val windowManager = context.getSystemService(Context.WINDOW_SERVICE) as WindowManager
    private val handler = Handler(Looper.getMainLooper())

    private val masks = mutableListOf<View>()
    private var shownMasks: List<Mask> = emptyList()
    private var warningView: View? = null
    private var warningStepToken = 0

    val isWarningShowing get() = warningView != null

    // ---- 가림막 ----

    /**
     * 가림막 하나.
     * @param blockTouches true면 아래 화면이 눌리지 않는다. false면 보이기만 하고 터치·스크롤은 아래로 통과한다.
     */
    data class Mask(val rect: Rect, val blockTouches: Boolean)

    /**
     * 주어진 영역들 위에 가림막을 띄운다.
     * 창을 지웠다 다시 만들면 깜빡이고 느려서, 이미 있는 창은 위치만 옮긴다.
     */
    fun showMasks(newMasks: List<Mask>) {
        if (newMasks == shownMasks) return
        shownMasks = newMasks
        while (masks.size > newMasks.size) removeSafely(masks.removeAt(masks.lastIndex))
        newMasks.forEachIndexed { i, mask ->
            val rect = mask.rect
            val params = maskParams(mask)
            if (i < masks.size) {
                fitIcon(masks[i], rect)
                windowManager.updateViewLayout(masks[i], params)
            } else {
                val view = createMaskView()
                fitIcon(view, rect)
                windowManager.addView(view, params)
                masks.add(view)
            }
        }
    }

    fun hideMasks() = showMasks(emptyList())

    private fun createMaskView() = TextView(context).apply {
        text = "🚫"
        gravity = Gravity.CENTER
        includeFontPadding = false
        background = GradientDrawable().apply {
            setColor(Color.rgb(30, 30, 30))
            cornerRadius = dp(12f)
        }
        // 터치를 소비해서 아래 버튼이 눌리지 않게 한다.
        setOnClickListener {
            Toast.makeText(context, "NoShorts가 숏폼을 막고 있어요", Toast.LENGTH_SHORT).show()
        }
    }

    /** 아이콘 크기를 가림막 크기에 맞춘다. (짧은 변의 40%, 최대 48dp) */
    private fun fitIcon(view: View, rect: Rect) {
        val size = minOf(minOf(rect.width(), rect.height()) * 0.4f, dp(48f))
        (view as TextView).setTextSize(TypedValue.COMPLEX_UNIT_PX, size)
    }

    private fun maskParams(mask: Mask) = baseParams(mask.rect.width(), mask.rect.height()).apply {
        val rect = mask.rect
        if (!mask.blockTouches) flags = flags or WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE
        gravity = Gravity.TOP or Gravity.START
        x = rect.left
        y = rect.top
    }

    // ---- 경고 화면 ----

    /**
     * 화면 전체를 덮는 경고 화면을 띄운다.
     * @param extraConfirms "N분만 보기"를 누른 뒤 한 번 더 띄울 확인 경고 수
     * @param onLeave 어느 단계에서든 "돌아가기"를 눌렀을 때
     * @param onAllow 마지막 단계에서 "보기"를 눌렀을 때
     */
    fun showWarning(extraConfirms: Int, onLeave: () -> Unit, onAllow: () -> Unit) {
        if (warningView != null) return
        hideMasks()

        val root = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setBackgroundColor(Color.argb(245, 20, 20, 20))
            val pad = dp(32f).toInt()
            setPadding(pad, pad, pad, pad)
            isClickable = true // 아래 화면으로 터치가 새지 않게 한다.
        }
        val params = baseParams(WindowManager.LayoutParams.MATCH_PARENT, WindowManager.LayoutParams.MATCH_PARENT)
        windowManager.addView(root, params)
        warningView = root
        showWarningStep(root, step = 0, extraConfirms, onLeave, onAllow)
    }

    /**
     * 경고 단계 하나를 그린다. 0단계는 첫 경고, 1단계부터는 추가 확인 경고다.
     * 창은 그대로 두고 안의 내용만 바꿔서 깜빡이지 않게 한다.
     */
    @SuppressLint("SetTextI18n")
    private fun showWarningStep(
        root: LinearLayout,
        step: Int,
        extraConfirms: Int,
        onLeave: () -> Unit,
        onAllow: () -> Unit,
    ) {
        root.removeAllViews()
        val token = ++warningStepToken

        val (titleText, subtitleText) = if (step == 0) {
            "숏폼을 보려고 해요" to "지금 정말 보고 싶은 건가요?\n잠깐 멈추고 생각해봐요."
        } else {
            val message = if (step == extraConfirms && extraConfirms > 1) {
                LAST_CONFIRM_MESSAGE
            } else {
                CONFIRM_MESSAGES[(step - 1) % CONFIRM_MESSAGES.size]
            }
            "정말 볼 건가요? ($step/$extraConfirms)" to message
        }
        val allowLabel = if (step == 0) "${ALLOW_MINUTES}분만 보기" else "그래도 볼래요"

        val title = TextView(context).apply {
            text = titleText
            setTextColor(Color.WHITE)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 26f)
            gravity = Gravity.CENTER
        }
        val subtitle = TextView(context).apply {
            text = subtitleText
            setTextColor(Color.argb(200, 255, 255, 255))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 16f)
            gravity = Gravity.CENTER
            setPadding(0, dp(12f).toInt(), 0, dp(40f).toInt())
        }
        val leave = Button(context).apply {
            text = "돌아가기"
            setOnClickListener {
                hideWarning()
                onLeave()
            }
        }
        val allow = Button(context).apply {
            isEnabled = false
            setOnClickListener {
                if (step < extraConfirms) {
                    showWarningStep(root, step + 1, extraConfirms, onLeave, onAllow)
                } else {
                    hideWarning()
                    onAllow()
                }
            }
        }
        val fullWidth = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT)
        root.addView(title)
        root.addView(subtitle)
        root.addView(leave, fullWidth)
        root.addView(allow, LinearLayout.LayoutParams(fullWidth))

        // "보기" 버튼은 몇 초 기다려야 눌린다. 충동적으로 바로 넘어가지 않게 하는 장치.
        var remaining = ALLOW_DELAY_SECONDS
        val tick = object : Runnable {
            override fun run() {
                if (warningView !== root || warningStepToken != token) return
                if (remaining > 0) {
                    allow.text = "$allowLabel (${remaining}초)"
                    remaining--
                    handler.postDelayed(this, 1000)
                } else {
                    allow.text = allowLabel
                    allow.isEnabled = true
                }
            }
        }
        tick.run()
    }

    /** 완전 차단 중 빠져나가는 동안 영상을 덮는 안내 화면. 버튼은 없고, 다 나가면 서비스가 걷는다. */
    fun showBlockedNotice() {
        if (warningView != null) return
        hideMasks()
        ++warningStepToken
        val root = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setBackgroundColor(Color.argb(250, 20, 20, 20))
            val pad = dp(32f).toInt()
            setPadding(pad, pad, pad, pad)
            isClickable = true // 아래 화면으로 터치가 새지 않게 한다.
            addView(TextView(context).apply {
                text = "🚫"
                gravity = Gravity.CENTER
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 56f)
            })
            addView(TextView(context).apply {
                text = "숏폼은 차단 중이에요"
                setTextColor(Color.WHITE)
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 24f)
                gravity = Gravity.CENTER
                setPadding(0, dp(16f).toInt(), 0, dp(8f).toInt())
            })
            addView(TextView(context).apply {
                text = "완전 차단 모드가 켜져 있어서 바로 빠져나갈게요."
                setTextColor(Color.argb(200, 255, 255, 255))
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 16f)
                gravity = Gravity.CENTER
            })
        }
        val params = baseParams(WindowManager.LayoutParams.MATCH_PARENT, WindowManager.LayoutParams.MATCH_PARENT)
        windowManager.addView(root, params)
        warningView = root
    }

    fun hideWarning() {
        warningView?.let { removeSafely(it) }
        warningView = null
    }

    fun hideAll() {
        hideMasks()
        hideWarning()
    }

    // ----

    private fun baseParams(width: Int, height: Int) = WindowManager.LayoutParams(
        width,
        height,
        WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
        WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
            WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
            WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
        PixelFormat.TRANSLUCENT,
    ).apply {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
        }
    }

    private fun removeSafely(view: View) {
        try {
            windowManager.removeView(view)
        } catch (_: IllegalArgumentException) {
            // 이미 제거된 뷰
        }
    }

    private fun dp(value: Float) =
        TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, value, context.resources.displayMetrics)

    companion object {
        const val ALLOW_MINUTES = 5
        const val ALLOW_DELAY_SECONDS = 5

        /** 추가 확인 경고에 차례로 보여줄 문구. 횟수가 더 많으면 처음부터 다시 쓴다. */
        private val CONFIRM_MESSAGES = listOf(
            "5분이 50분이 되기 쉬워요.\n원래 하려던 일을 떠올려봐요.",
            "지금까지 참은 게 아까워요.\n조금만 더 버텨봐요.",
            "보고 나면 기분이 나아질까요?\n아니라면 돌아가요.",
            "물 한 잔 마시고 와도 늦지 않아요.",
        )
        private const val LAST_CONFIRM_MESSAGE = "마지막으로 물어볼게요.\n정말 지금 봐야 하나요?"
    }
}
