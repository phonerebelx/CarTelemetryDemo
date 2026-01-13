package com.example.cartelemetrydemo.publisher

class SpeedPublisher : Publisher<Int> {
    private val subscribers = mutableListOf<(Int) -> Unit>()

    override fun subscribe(handler: (Int) -> Unit) {
        subscribers.add(handler)
    }

    override fun publish(value: Int) {
        subscribers.forEach { it(value) }
    }
}
