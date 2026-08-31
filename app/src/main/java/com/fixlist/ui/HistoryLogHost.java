package com.fixlist.ui;

/**
 * Реализуется фрагментами, у которых есть экран «История изменений»
 * (Склад, Клиенты). MainActivity вызывает showHistoryDialog() у текущего
 * фрагмента по нажатию на общую кнопку истории.
 */
public interface HistoryLogHost {
    void showHistoryDialog();
}
