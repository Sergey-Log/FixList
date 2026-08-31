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
import com.fixlist.data.database.dao.PartDao;
import com.fixlist.data.database.entity.CashOperation;
import com.fixlist.data.database.entity.Employee;
import com.fixlist.data.database.entity.Client;
import com.fixlist.data.database.entity.HistoryLog;
import com.fixlist.data.database.entity.Order;
import com.fixlist.data.database.entity.OrderItem;
import com.fixlist.data.database.entity.Part;

@Database(
        entities = { Part.class, Order.class, OrderItem.class, Client.class, HistoryLog.class, CashOperation.class, Employee.class },
        version = 12,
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
                                    MIGRATION_11_12
                            )
                            .build();
                }
            }
        }
        return INSTANCE;
    }
}
