package com.fixlist.ui.access;

import com.fixlist.R;
import com.fixlist.access.Permission;

/** Подписи прав для экранов (русский и английский берутся из строковых ресурсов). */
public final class PermissionLabels {

    private PermissionLabels() {}

    public static int resId(Permission p) {
        switch (p) {
            case ORDERS_VIEW:   return R.string.permission_orders_view;
            case ORDERS_CREATE: return R.string.permission_orders_create;
            case ORDERS_EDIT:   return R.string.permission_orders_edit;
            case PAYOUTS_VIEW:  return R.string.permission_payouts_view;
            case STOCK_VIEW:    return R.string.permission_stock_view;
            case STOCK_EDIT:    return R.string.permission_stock_edit;
            case CASH_VIEW:     return R.string.permission_cash_view;
            case CASH_EDIT:     return R.string.permission_cash_edit;
            case REPORTS:       return R.string.permission_reports;
            case CLIENTS_VIEW:  return R.string.permission_clients_view;
            case CLIENTS_EDIT:
            default:            return R.string.permission_clients_edit;
        }
    }
}
