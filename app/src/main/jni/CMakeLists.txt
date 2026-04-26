cmake_minimum_required(VERSION 3.10.0)

project("my native library")

add_library(
        terminal
        SHARED
        terminal.cpp
)

target_link_libraries(
    terminal
    log
)


