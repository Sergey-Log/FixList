package com.fixlist.ui;

import androidx.annotation.NonNull;
import androidx.fragment.app.Fragment;
import androidx.fragment.app.FragmentActivity;
import androidx.viewpager2.adapter.FragmentStateAdapter;
import android.util.SparseArray;

import com.fixlist.ui.clients.ClientsFragment;
import com.fixlist.ui.orders.OrdersFragment;
import com.fixlist.ui.parts.PartsFragment;

/**
 * Адаптер для ViewPager2.
 * Позиции: 0 = Склад, 1 = Заказы, 2 = Клиенты
 */
public class MainPagerAdapter extends FragmentStateAdapter {

    private final SparseArray<Fragment> fragments = new SparseArray<>();

    public MainPagerAdapter(@NonNull FragmentActivity fragmentActivity) {
        super(fragmentActivity);
    }

    @NonNull
    @Override
    public Fragment createFragment(int position) {
        Fragment fragment;
        switch (position) {
            case 0:
                fragment = new PartsFragment();
                break;
            case 1:
                fragment = new OrdersFragment();
                break;
            case 2:
                fragment = new ClientsFragment();
                break;
            default:
                fragment = new PartsFragment();
        }
        fragments.put(position, fragment);
        return fragment;
    }

    /** Получить уже созданный фрагмент по позиции (может быть null, если ещё не создан). */
    public Fragment getFragment(int position) {
        return fragments.get(position);
    }

    @Override
    public int getItemCount() {
        return 3;
    }
}