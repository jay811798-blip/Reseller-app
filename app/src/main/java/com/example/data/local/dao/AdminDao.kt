package com.example.data.local.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import com.example.data.local.entity.AdminEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface AdminDao {
    @Query("SELECT * FROM admin_account WHERE id = 1 LIMIT 1")
    fun observeAdmin(): Flow<AdminEntity?>

    @Query("SELECT * FROM admin_account WHERE id = 1 LIMIT 1")
    suspend fun getAdmin(): AdminEntity?

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertIgnore(admin: AdminEntity): Long

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAdmin(admin: AdminEntity)

    @Update
    suspend fun updateAdmin(admin: AdminEntity)
}
