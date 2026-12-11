package de.streamvault.app

import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.RippleDrawable
import android.graphics.drawable.StateListDrawable
import android.view.Gravity
import android.widget.TextView

object Ui {
    val bg=Color.rgb(13,18,26)
    val panel=Color.rgb(26,34,46)
    val gold=Color.rgb(222,185,121)
    val muted=Color.rgb(166,177,192)
    fun dp(c: Context,n:Int)=(n*c.resources.displayMetrics.density+0.5f).toInt()
    fun shape(c:Context,color:Int,r:Int=14)=GradientDrawable().apply {
        setColor(color); cornerRadius=dp(c,r).toFloat()
    }
    fun label(c:Context,value:String,size:Float,color:Int=Color.WHITE,bold:Boolean=false)=TextView(c).apply {
        text=value; textSize=size; setTextColor(color)
        if(bold) setTypeface(null,Typeface.BOLD)
    }
    fun action(c:Context,value:String,selected:Boolean=false,click:()->Unit)=label(c,value,14f,if(selected) bg else gold,true).apply {
        gravity=Gravity.CENTER; minHeight=dp(c,48)
        setPadding(dp(c,10),dp(c,8),dp(c,10),dp(c,8))
        val normal=if(selected) gold else panel
        val focused=shape(c,normal,12).apply { setStroke(dp(c,3),if(selected) Color.WHITE else gold) }
        val states=StateListDrawable().apply {
            addState(intArrayOf(android.R.attr.state_focused),focused)
            addState(intArrayOf(),shape(c,normal,12))
        }
        background=RippleDrawable(ColorStateList.valueOf(0x33FFFFFF),states,null)
        isClickable=true; isFocusable=true; setOnClickListener { click() }
    }
}
