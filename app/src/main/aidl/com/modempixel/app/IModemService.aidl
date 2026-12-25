package com.modempixel.app;

interface IModemService {
    int exec(String command);
    void destroy();
}
