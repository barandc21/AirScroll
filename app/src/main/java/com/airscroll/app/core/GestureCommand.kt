package com.airscroll.app.core

enum class Mode { AUTO, CURSOR, SCROLL }
enum class Hold { NONE, BACK, HOME, SLEEP, WAKE }

sealed interface GestureCommand {
    data class Tap(val x: Float, val y: Float) : GestureCommand
    data class LongPress(val x: Float, val y: Float) : GestureCommand
    data object GlobalBack : GestureCommand
    data object GlobalHome : GestureCommand
    data object ToggleSleep : GestureCommand
    data object SwipeNext : GestureCommand
    data object SwipePrevious : GestureCommand
}
