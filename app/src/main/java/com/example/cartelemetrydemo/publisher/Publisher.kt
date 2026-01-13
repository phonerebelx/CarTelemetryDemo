package com.example.cartelemetrydemo.publisher


interface Publisher<T> {
    fun subscribe(handler: (T) -> Unit)
    fun publish(value: T)
}