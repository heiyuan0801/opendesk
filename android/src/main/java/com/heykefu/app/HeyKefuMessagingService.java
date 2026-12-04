package com.heykefu.app;

import androidx.annotation.NonNull;

import com.google.firebase.messaging.FirebaseMessagingService;
import com.google.firebase.messaging.RemoteMessage;

public final class HeyKefuMessagingService extends FirebaseMessagingService {
    @Override public void onNewToken(@NonNull String token) {
        ((HeyKefuApplication) getApplication()).push().tokenChanged();
    }

    @Override public void onMessageReceived(@NonNull RemoteMessage message) {
        ((HeyKefuApplication) getApplication()).push().receive(message.getData());
    }
}
