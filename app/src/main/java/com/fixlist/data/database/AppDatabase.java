package com.fixlist.data.database;

import android.content.Context;
import androidx.annotation.NonNull;
import androidx.room.Database;
import androidx.room.Room;
import androidx.room.RoomDatabase;
import androidx.room.migration.Migration;
import androidx.sqlite.db.SupportSQLiteDatabase;

import com.fixlist.data.database.dao.CashOperationDao;
import com.fixlist.data.database.dao.EmployeeDao;
import com.fixlist.data.database.dao.ClientDao;
import com.fixlist.data.database.dao.HistoryLogDao;
import com.fixlist.data.database.dao.OrderDao;
import com.fixlist.data.database.dao.OrderTemplateDao;
import com.fixlist.data.database.dao.PartDao;
import com.fixlist.data.database.dao.StockMovementDao;
import com.fixlist.data.database.dao.StockReceiptDao;
import com.fixlist.data.database.dao.SyncTombstoneDao;
import com.fixlist.data.database.entity.CashOperation;
import com.fixlist.data.database.entity.Employee;
import com.fixlist.data.database.entity.Client;
import com.fixlist.data.database.entity.HistoryLog;
import com.fixlist.data.database.entity.Order;
import com.fixlist.data.database.entity.OrderItem;
import com.fixlist.data.database.entity.OrderTemplate;
import com.fixlist.data.database.entity.Part;
import com.fixlist.data.database.entity.StockMovement;
import com.fixlist.data.database.entity.StockReceipt;
import com.fixlist.data.database.entity.SyncTombstone;

@Database(
        entities = { Part.class, Order.class, OrderItem.class, Client.class, HistoryLog.class,
                CashOperation.class, Employee.class, OrderTemplate.class, StockReceipt.class,
                SyncTombstone.class, StockMovement.class },
        version = 20,
        exportSchema = false
)
public abstract class AppDatabase extends RoomDatabase {

    private static final String DATABASE_NAME = "fixlist_database";
    private static volatile AppDatabase INSTANCE;

    public abstract PartDao partDao();
    public abstract OrderDao orderDao();
    public abstract ClientDao clientDao();
    public abstract HistoryLogDao historyLogDao();
    public abstract CashOperationDao cashOperationDao();
    public abstract EmployeeDao employeeDao();
    public abstract OrderTemplateDao orderTemplateDao();
    public abstract StockReceiptDao stockReceiptDao();
    public abstract SyncTombstoneDao syncTombstoneDao();
    public abstract StockMovementDao stockMovementDao();

    static final Migration MIGRATION_1_2 = new Migration(1, 2) {
        @Override public void migrate(@NonNull SupportSQLiteDatabase db) {
            db.execSQL("CREATE TABLE IF NOT EXISTS `clients` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,`name` TEXT,`phone` TEXT,`email` TEXT,`address` TEXT,`notes` TEXT,`createdAt` INTEGER NOT NULL DEFAULT 0)");
        }
    };

    static final Migration MIGRATION_2_3 = new Migration(2, 3) {
        @Override public void migrate(@NonNull SupportSQLiteDatabase db) {
            db.execSQL("CREATE TABLE IF NOT EXISTS `order_items` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,`orderId` INTEGER NOT NULL DEFAULT 0,`partId` INTEGER NOT NULL DEFAULT 0,`partName` TEXT,`quantity` INTEGER NOT NULL DEFAULT 1,`price` REAL NOT NULL DEFAULT 0)");
        }
    };

    static final Migration MIGRATION_3_4 = new Migration(3, 4) {
        @Override public void migrate(@NonNull SupportSQLiteDatabase db) {
            db.execSQL("ALTER TABLE `orders` ADD COLUMN `workPrice` REAL NOT NULL DEFAULT 0");
        }
    };

    static final Migration MIGRATION_4_5 = new Migration(4, 5) {
        @Override public void migrate(@NonNull SupportSQLiteDatabase db) {
            db.execSQL("ALTER TABLE `orders` ADD COLUMN `photoPath` TEXT");
        }
    };

    static final Migration MIGRATION_5_6 = new Migration(5, 6) {
        @Override public void migrate(@NonNull SupportSQLiteDatabase db) {
            db.execSQL("ALTER TABLE `parts` ADD COLUMN `photoPath` TEXT");
        }
    };

    static final Migration MIGRATION_6_7 = new Migration(6, 7) {
        @Override public void migrate(@NonNull SupportSQLiteDatabase db) {
            db.execSQL("ALTER TABLE `order_items` ADD COLUMN `buyCost` REAL NOT NULL DEFAULT 0");
        }
    };

    static final Migration MIGRATION_7_8 = new Migration(7, 8) {
        @Override public void migrate(@NonNull SupportSQLiteDatabase db) {
            db.execSQL("CREATE TABLE IF NOT EXISTS `history_log` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,`category` TEXT,`action` TEXT,`description` TEXT,`timestamp` INTEGER NOT NULL DEFAULT 0)");
        }
    };

    static final Migration MIGRATION_8_9 = new Migration(8, 9) {
        @Override public void migrate(@NonNull SupportSQLiteDatabase db) {
            db.execSQL("ALTER TABLE `orders` ADD COLUMN `paymentStatus` INTEGER NOT NULL DEFAULT 0");
        }
    };

    static final Migration MIGRATION_9_10 = new Migration(9, 10) {
        @Override public void migrate(@NonNull SupportSQLiteDatabase db) {
            db.execSQL("CREATE TABLE IF NOT EXISTS `cash_operations` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,`amount` REAL NOT NULL DEFAULT 0,`description` TEXT,`timestamp` INTEGER NOT NULL DEFAULT 0)");
        }
    };

    static final Migration MIGRATION_10_11 = new Migration(10, 11) {
        @Override public void migrate(@NonNull SupportSQLiteDatabase db) {
            db.execSQL("CREATE TABLE IF NOT EXISTS `employees` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,`name` TEXT)");
            db.execSQL("ALTER TABLE `orders` ADD COLUMN `receivedByEmployeeId` INTEGER");
            db.execSQL("ALTER TABLE `orders` ADD COLUMN `completedByEmployeeId` INTEGER");
        }
    };

    static final Migration MIGRATION_11_12 = new Migration(11, 12) {
        @Override public void migrate(@NonNull SupportSQLiteDatabase db) {
            db.execSQL("ALTER TABLE `employees` ADD COLUMN `role` TEXT DEFAULT 'employee'");
        }
    };

    static final Migration MIGRATION_12_13 = new Migration(12, 13) {
        @Override public void migrate(@NonNull SupportSQLiteDatabase db) {
            // Пункт 2: ручной ввод общей суммы заказа (null = считать автоматически)
            db.execSQL("ALTER TABLE `orders` ADD COLUMN `manualTotal` REAL");
            // Пункт 7: статус «Оповещён»
            db.execSQL("ALTER TABLE `orders` ADD COLUMN `notified` INTEGER NOT NULL DEFAULT 0");
            // Пункт 10: дата смены статуса заказа
            db.execSQL("ALTER TABLE `orders` ADD COLUMN `statusChangedAt` INTEGER NOT NULL DEFAULT 0");
            db.execSQL("UPDATE `orders` SET `statusChangedAt` = `createdAt` WHERE `statusChangedAt` = 0");
            // Пункт 8: ручная корректировка начислений сотрудникам по заказу
            db.execSQL("ALTER TABLE `orders` ADD COLUMN `receivedPayoutOverride` REAL");
            db.execSQL("ALTER TABLE `orders` ADD COLUMN `completedPayoutOverride` REAL");
            // Пункт 6: дополнительные номера телефонов клиента
            db.execSQL("ALTER TABLE `clients` ADD COLUMN `extraPhones` TEXT");
            // Пункт 11: местоположение запчасти на складе
            db.execSQL("ALTER TABLE `parts` ADD COLUMN `location` TEXT");
            // Пункт 4: тип операции с кассой (0 = изъятие, 1 = внесение)
            db.execSQL("ALTER TABLE `cash_operations` ADD COLUMN `type` INTEGER NOT NULL DEFAULT 0");
        }
    };

    static final Migration MIGRATION_13_14 = new Migration(13, 14) {
        @Override public void migrate(@NonNull SupportSQLiteDatabase db) {
            // Пункт 1: таблица шаблонов заказов для часто повторяющихся услуг
            db.execSQL("CREATE TABLE IF NOT EXISTS `order_templates` (" +
                    "`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, " +
                    "`name` TEXT NOT NULL, " +
                    "`deviceType` TEXT, " +
                    "`description` TEXT, " +
                    "`workPrice` REAL NOT NULL DEFAULT 0)");
        }
    };

    static final Migration MIGRATION_14_15 = new Migration(14, 15) {
        @Override public void migrate(@NonNull SupportSQLiteDatabase db) {
            // Пункт 3: ожидаемая дата/время выдачи заказа
            db.execSQL("ALTER TABLE `orders` ADD COLUMN `dueAt` INTEGER");
        }
    };

    static final Migration MIGRATION_15_16 = new Migration(15, 16) {
        @Override public void migrate(@NonNull SupportSQLiteDatabase db) {
            // Пункт 3: возможность прикрепить к заказу больше одного фото
            db.execSQL("ALTER TABLE `orders` ADD COLUMN `extraPhotoPaths` TEXT");
        }
    };

    static final Migration MIGRATION_16_17 = new Migration(16, 17) {
        @Override public void migrate(@NonNull SupportSQLiteDatabase db) {
            // Убираем искусственное разделение "основное фото" (photoPath) / "остальные
            // фото" (extraPhotoPaths) — они существовали только из-за исторической
            // особенности UI (было отдельное большое фото + мелкие снизу) и давно не
            // отражают реальную модель данных: сейчас это просто список фото заказа.
            // SQLite на многих версиях Android не поддерживает ALTER TABLE ... DROP COLUMN,
            // поэтому таблицу пересоздаём целиком — это единственный надёжный способ
            // одновременно и убрать старые колонки, и не потерять уже сохранённые данные.
            db.execSQL("CREATE TABLE IF NOT EXISTS `orders_new` (" +
                    "`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, " +
                    "`clientName` TEXT, " +
                    "`clientPhone` TEXT, " +
                    "`deviceInfo` TEXT, " +
                    "`problem` TEXT, " +
                    "`status` INTEGER NOT NULL, " +
                    "`paymentStatus` INTEGER NOT NULL, " +
                    "`workPrice` REAL NOT NULL, " +
                    "`photoPaths` TEXT, " +
                    "`receivedByEmployeeId` INTEGER, " +
                    "`completedByEmployeeId` INTEGER, " +
                    "`createdAt` INTEGER NOT NULL, " +
                    "`updatedAt` INTEGER NOT NULL, " +
                    "`manualTotal` REAL, " +
                    "`notified` INTEGER NOT NULL, " +
                    "`statusChangedAt` INTEGER NOT NULL, " +
                    "`receivedPayoutOverride` REAL, " +
                    "`completedPayoutOverride` REAL, " +
                    "`dueAt` INTEGER)");

            db.execSQL("INSERT INTO `orders_new` (" +
                    "`id`,`clientName`,`clientPhone`,`deviceInfo`,`problem`,`status`,`paymentStatus`," +
                    "`workPrice`,`photoPaths`,`receivedByEmployeeId`,`completedByEmployeeId`,`createdAt`," +
                    "`updatedAt`,`manualTotal`,`notified`,`statusChangedAt`,`receivedPayoutOverride`," +
                    "`completedPayoutOverride`,`dueAt`) " +
                    "SELECT `id`,`clientName`,`clientPhone`,`deviceInfo`,`problem`,`status`,`paymentStatus`," +
                    "`workPrice`, " +
                    "CASE " +
                    "  WHEN `photoPath` IS NULL OR `photoPath` = '' THEN `extraPhotoPaths` " +
                    "  WHEN `extraPhotoPaths` IS NULL OR `extraPhotoPaths` = '' THEN `photoPath` " +
                    "  ELSE `photoPath` || ';' || `extraPhotoPaths` " +
                    "END, " +
                    "`receivedByEmployeeId`,`completedByEmployeeId`,`createdAt`,`updatedAt`,`manualTotal`," +
                    "`notified`,`statusChangedAt`,`receivedPayoutOverride`,`completedPayoutOverride`,`dueAt` " +
                    "FROM `orders`");

            db.execSQL("DROP TABLE `orders`");
            db.execSQL("ALTER TABLE `orders_new` RENAME TO `orders`");
        }
    };

    static final Migration MIGRATION_17_18 = new Migration(17, 18) {
        @Override public void migrate(@NonNull SupportSQLiteDatabase db) {
            // Согласие клиента на обработку персональных данных (152-ФЗ).
            // Необязательное поле, по умолчанию не отмечено — не влияет на существующие записи.
            db.execSQL("ALTER TABLE `clients` ADD COLUMN `consentObtained` INTEGER NOT NULL DEFAULT 0");
            db.execSQL("ALTER TABLE `clients` ADD COLUMN `consentDate` INTEGER");
        }
    };

    static final Migration MIGRATION_18_19 = new Migration(18, 19) {
        @Override public void migrate(@NonNull SupportSQLiteDatabase db) {
            // Только добавление колонок и таблицы: существующие данные не меняются.

            // Конструктор профиля: значения полей карточки заказа (JSON). У старых заказов NULL,
            // они по-прежнему читаются из deviceInfo/problem.
            db.execSQL("ALTER TABLE `orders` ADD COLUMN `customFields` TEXT");

            // Автосписание склада: у существующих позиций 0, т.е. «склад не списывался».
            db.execSQL("ALTER TABLE `order_items` ADD COLUMN `stockDeducted` INTEGER NOT NULL DEFAULT 0");

            // Права и вход по PIN. Хэш PIN и соль хранятся отдельно, открытый PIN не хранится.
            db.execSQL("ALTER TABLE `employees` ADD COLUMN `permissions` INTEGER NOT NULL DEFAULT 0");
            db.execSQL("ALTER TABLE `employees` ADD COLUMN `appAccess` INTEGER NOT NULL DEFAULT 0");
            db.execSQL("ALTER TABLE `employees` ADD COLUMN `pinHash` TEXT");
            db.execSQL("ALTER TABLE `employees` ADD COLUMN `pinSalt` TEXT");

            // Автор действия в журнале изменений. У старых записей authorId = 0, authorName = NULL.
            db.execSQL("ALTER TABLE `history_log` ADD COLUMN `authorId` INTEGER NOT NULL DEFAULT 0");
            db.execSQL("ALTER TABLE `history_log` ADD COLUMN `authorName` TEXT");

            // История приходов и закупочных цен.
            db.execSQL("CREATE TABLE IF NOT EXISTS `stock_receipts` (" +
                    "`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, " +
                    "`partId` INTEGER NOT NULL, " +
                    "`partName` TEXT, " +
                    "`quantity` INTEGER NOT NULL, " +
                    "`buyPrice` REAL NOT NULL, " +
                    "`avgBuyPriceAfter` REAL NOT NULL, " +
                    "`timestamp` INTEGER NOT NULL, " +
                    "`authorId` INTEGER NOT NULL, " +
                    "`authorName` TEXT)");
        }
    };

    static final Migration MIGRATION_19_20 = new Migration(19, 20) {
        @Override public void migrate(@NonNull SupportSQLiteDatabase db) {
            // Этап B: только аддитивные изменения для двусторонней синхронизации между устройствами.
            // У каждой синхронизируемой сущности появляются глобальный uuid и время изменения updatedAt.
            String uuidExpr = "lower(hex(randomblob(4)) || '-' || hex(randomblob(2)) || '-4' || " +
                    "substr(hex(randomblob(2)), 2) || '-' || substr('89ab', abs(random()) % 4 + 1, 1) || " +
                    "substr(hex(randomblob(2)), 2) || '-' || hex(randomblob(6)))";

            db.execSQL("ALTER TABLE `parts` ADD COLUMN `uuid` TEXT");
            db.execSQL("ALTER TABLE `parts` ADD COLUMN `updatedAt` INTEGER NOT NULL DEFAULT 0");
            db.execSQL("UPDATE `parts` SET `uuid` = " + uuidExpr + ", `updatedAt` = 1 WHERE `uuid` IS NULL");

            db.execSQL("ALTER TABLE `clients` ADD COLUMN `uuid` TEXT");
            db.execSQL("ALTER TABLE `clients` ADD COLUMN `updatedAt` INTEGER NOT NULL DEFAULT 0");
            db.execSQL("UPDATE `clients` SET `uuid` = " + uuidExpr + ", `updatedAt` = CASE WHEN `createdAt` > 0 THEN `createdAt` ELSE 1 END WHERE `uuid` IS NULL");

            db.execSQL("ALTER TABLE `employees` ADD COLUMN `uuid` TEXT");
            db.execSQL("ALTER TABLE `employees` ADD COLUMN `updatedAt` INTEGER NOT NULL DEFAULT 0");
            db.execSQL("ALTER TABLE `employees` ADD COLUMN `firebaseUid` TEXT");
            db.execSQL("UPDATE `employees` SET `uuid` = " + uuidExpr + ", `updatedAt` = 1 WHERE `uuid` IS NULL");

            db.execSQL("ALTER TABLE `orders` ADD COLUMN `uuid` TEXT");
            db.execSQL("UPDATE `orders` SET `uuid` = " + uuidExpr + " WHERE `uuid` IS NULL");

            db.execSQL("ALTER TABLE `cash_operations` ADD COLUMN `uuid` TEXT");
            db.execSQL("ALTER TABLE `cash_operations` ADD COLUMN `updatedAt` INTEGER NOT NULL DEFAULT 0");
            db.execSQL("UPDATE `cash_operations` SET `uuid` = " + uuidExpr + ", `updatedAt` = CASE WHEN `timestamp` > 0 THEN `timestamp` ELSE 1 END WHERE `uuid` IS NULL");

            db.execSQL("ALTER TABLE `history_log` ADD COLUMN `uuid` TEXT");
            db.execSQL("UPDATE `history_log` SET `uuid` = " + uuidExpr + " WHERE `uuid` IS NULL");

            db.execSQL("ALTER TABLE `stock_receipts` ADD COLUMN `uuid` TEXT");
            db.execSQL("ALTER TABLE `stock_receipts` ADD COLUMN `partUuid` TEXT");
            db.execSQL("UPDATE `stock_receipts` SET `uuid` = " + uuidExpr + " WHERE `uuid` IS NULL");
            db.execSQL("UPDATE `stock_receipts` SET `partUuid` = (SELECT `uuid` FROM `parts` WHERE `parts`.`id` = `stock_receipts`.`partId`)");

            db.execSQL("ALTER TABLE `order_templates` ADD COLUMN `uuid` TEXT");
            db.execSQL("ALTER TABLE `order_templates` ADD COLUMN `updatedAt` INTEGER NOT NULL DEFAULT 0");
            db.execSQL("UPDATE `order_templates` SET `uuid` = " + uuidExpr + ", `updatedAt` = 1 WHERE `uuid` IS NULL");

            // Пометки об удалении записей для распространения удалений при слиянии.
            db.execSQL("CREATE TABLE IF NOT EXISTS `sync_tombstones` (" +
                    "`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, " +
                    "`entityType` TEXT NOT NULL, " +
                    "`entityUuid` TEXT NOT NULL, " +
                    "`deletedAt` INTEGER NOT NULL)");

            // Журнал дельт остатков склада для сходящегося слияния между несколькими телефонами.
            db.execSQL("CREATE TABLE IF NOT EXISTS `stock_movements` (" +
                    "`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, " +
                    "`uuid` TEXT NOT NULL, " +
                    "`partUuid` TEXT NOT NULL, " +
                    "`partId` INTEGER NOT NULL, " +
                    "`delta` INTEGER NOT NULL, " +
                    "`reason` TEXT, " +
                    "`timestamp` INTEGER NOT NULL, " +
                    "`authorId` INTEGER NOT NULL, " +
                    "`authorName` TEXT)");
        }
    };

    @NonNull
    public static AppDatabase getInstance(@NonNull Context context) {
        if (INSTANCE == null) {
            synchronized (AppDatabase.class) {
                if (INSTANCE == null) {
                    INSTANCE = Room.databaseBuilder(
                                    context.getApplicationContext(),
                                    AppDatabase.class,
                                    DATABASE_NAME
                            )
                            .addMigrations(
                                    MIGRATION_1_2,
                                    MIGRATION_2_3,
                                    MIGRATION_3_4,
                                    MIGRATION_4_5,
                                    MIGRATION_5_6,
                                    MIGRATION_6_7,
                                    MIGRATION_7_8,
                                    MIGRATION_8_9,
                                    MIGRATION_9_10,
                                    MIGRATION_10_11,
                                    MIGRATION_11_12,
                                    MIGRATION_12_13,
                                    MIGRATION_13_14,
                                    MIGRATION_14_15,
                                    MIGRATION_15_16,
                                    MIGRATION_16_17,
                                    MIGRATION_17_18,
                                    MIGRATION_18_19,
                                    MIGRATION_19_20
                            )
                            .build();
                }
            }
        }
        return INSTANCE;
    }
}
