package com.fixlist.ui.clients;

import android.content.Context;

import androidx.annotation.NonNull;
import androidx.lifecycle.ViewModel;
import androidx.lifecycle.ViewModelProvider;

/**
 * Factory для создания ClientViewModel.
 */
public class ClientViewModelFactory implements ViewModelProvider.Factory {

    private final Context context;

    public ClientViewModelFactory(Context context) {
        this.context = context;
    }

    @NonNull
    @Override
    public <T extends ViewModel> T create(@NonNull Class<T> modelClass) {
        if (modelClass.isAssignableFrom(ClientViewModel.class)) {
            return (T) new ClientViewModel(context);
        }
        throw new IllegalArgumentException("Unknown ViewModel class");
    }
}