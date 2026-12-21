package com.airscroll.app.core

sealed interface GestureCommand {
    data object SwipeNext : GestureCommand
    data object SwipePrevious : GestureCommand
}
