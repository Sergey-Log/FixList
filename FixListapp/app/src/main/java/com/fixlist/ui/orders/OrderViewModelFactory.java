package com.fixlist.ui.orders;

import android.content.Context;

import androidx.annotation.NonNull;
import androidx.lifecycle.ViewModel;
import androidx.lifecycle.ViewModelProvider;

/**
 * Фабрика {@link OrderViewModel} с контекстом приложения для доступа к БД.
 */
public class OrderViewModelFactory implements ViewModelProvider.Factory {

    private final Context appContext;

    public OrderViewModelFactory(@NonNull Context context) {
        this.appContext = context.getApplicationContext();
    }

    @NonNull
    @Override
    @SuppressWarnings("unchecked")
    public <T extends ViewModel> T create(@NonNull Class<T> modelClass) {
        if (OrderViewModel.class.equals(modelClass)) {
            return (T) new OrderViewModel(appContext);
        }
        throw new IllegalArgumentException("Неизвестный ViewModel: " + modelClass);
    }
}
