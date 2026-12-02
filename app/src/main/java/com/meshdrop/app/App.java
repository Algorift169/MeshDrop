package com.meshdrop.app;

import android.app.Application;

import com.meshdrop.messaging.ChatNotifications;

/*
Dear progammer, when i started this project, Only Allah and I knew what I was doing 
and how was it even workng. But as I successfully wasted days after this bullshit,
and finally completed version-1, Only Allah knows how is this even working. 

So if you are a programmer and you are reading this, try to figuire out what the f**** is
going on here, and if you can understand it, then wake up from your sleep cz u 
just might be the next messiah of programming.

And if u fail to understand it, then increase the counter of total wasted hours: 465.

GOOD LUCK...!

*/

public class App extends Application {
    @Override
    public void onCreate() {
        super.onCreate();
        ChatNotifications.createChannel(this);
    }
}