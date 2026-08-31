package com.fixlist.ui.parts;

import android.content.Context;

import androidx.annotation.NonNull;
import androidx.lifecycle.ViewModel;
import androidx.lifecycle.ViewModelProvider;

/**
 * Фабрика для создания {@link PartsViewModel} с передачей {@link Context} приложения.
 */
public class PartsViewModelFactory implements ViewModelProvider.Factory {

    private final Context appContext;

    public PartsViewModelFactory(@NonNull Context context) {
        this.appContext = context.getApplicationContext();
    }

    @NonNull
    @Override
    @SuppressWarnings("unchecked")
    public <T extends ViewModel> T create(@NonNull Class<T> modelClass) {
        if (PartsViewModel.class.equals(modelClass)) {
            return (T) new PartsViewModel(appContext);
        }
        throw new IllegalArgumentException("Неизвестный ViewModel: " + modelClass);
    }
}
