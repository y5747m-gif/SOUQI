package com.handmotion.ai.data

import androidx.room.Dao
import androidx.room.Delete
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

@Dao
interface GestureDao {
    @Query("SELECT * FROM gestures ORDER BY enabled DESC, createdAt DESC")
    fun observeAll(): Flow<List<Gesture>>

    @Query("SELECT * FROM gestures ORDER BY createdAt DESC")
    suspend fun listAll(): List<Gesture>

    @Query("SELECT * FROM gestures WHERE enabled = 1")
    suspend fun listEnabled(): List<Gesture>

    @Query("SELECT * FROM gestures WHERE id = :id")
    suspend fun getById(id: String): Gesture?

    @Query("SELECT * FROM gestures WHERE name LIKE '%' || :q || '%' ORDER BY createdAt DESC")
    fun search(q: String): Flow<List<Gesture>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(gesture: Gesture)

    @Update
    suspend fun update(gesture: Gesture)

    @Delete
    suspend fun delete(gesture: Gesture)

    @Query("DELETE FROM gestures WHERE id = :id")
    suspend fun deleteById(id: String)

    @Query("SELECT COUNT(*) FROM gestures")
    suspend fun count(): Int
}

@Dao
interface GestureSequenceDao {
    @Query("SELECT * FROM gesture_sequences ORDER BY createdAt DESC")
    fun observeAll(): Flow<List<GestureSequence>>

    @Query("SELECT * FROM gesture_sequences ORDER BY createdAt DESC")
    suspend fun listAll(): List<GestureSequence>

    @Query("SELECT * FROM gesture_sequences WHERE enabled = 1")
    suspend fun listEnabled(): List<GestureSequence>

    @Query("SELECT * FROM gesture_sequences WHERE id = :id")
    suspend fun getById(id: String): GestureSequence?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(sequence: GestureSequence)

    @Update
    suspend fun update(sequence: GestureSequence)

    @Delete
    suspend fun delete(sequence: GestureSequence)

    @Query("DELETE FROM gesture_sequences WHERE id = :id")
    suspend fun deleteById(id: String)
}
