package com.example.thakirati

import android.app.Activity
import android.app.AlertDialog
import android.content.ContentUris
import android.content.ContentValues
import android.content.Intent
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import android.graphics.Typeface
import android.net.Uri
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.widget.*
import android.text.Editable
import android.text.TextWatcher

data class Note(val id: Long, val category: String, val title: String, val body: String, val attachments: String)

class Store(activity: Activity) : SQLiteOpenHelper(activity, "thakirati.db", null, 1) {
    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL("CREATE TABLE categories(name TEXT PRIMARY KEY)")
        db.execSQL("CREATE TABLE notes(id INTEGER PRIMARY KEY AUTOINCREMENT, category TEXT NOT NULL, title TEXT NOT NULL, body TEXT NOT NULL, attachments TEXT NOT NULL DEFAULT '')")
        db.execSQL("INSERT INTO categories(name) VALUES('عام')")
    }
    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {}
    fun categories(): List<String> {
        val out = mutableListOf<String>()
        readableDatabase.rawQuery("SELECT name FROM categories ORDER BY name", null).use { c -> while(c.moveToNext()) out.add(c.getString(0)) }
        return out
    }
    fun addCategory(name: String): Boolean {
        return try { writableDatabase.execSQL("INSERT INTO categories(name) VALUES(?)", arrayOf(name.trim())); true } catch (_: Exception) { false }
    }
    fun addNote(category: String, title: String, body: String, attachments: String) {
        val v = ContentValues().apply { put("category", category); put("title", title); put("body", body); put("attachments", attachments) }
        writableDatabase.insert("notes", null, v)
    }
    fun updateAttachments(id: Long, value: String) {
        writableDatabase.execSQL("UPDATE notes SET attachments=? WHERE id=?", arrayOf(value, id))
    }
    fun notes(query: String = "", category: String? = null): List<Note> {
        val list = mutableListOf<Note>()
        val sql = StringBuilder("SELECT id,category,title,body,attachments FROM notes WHERE 1=1")
        val args = mutableListOf<String>()
        if (!category.isNullOrBlank() && category != "الكل") { sql.append(" AND category=?"); args.add(category) }
        if (query.isNotBlank()) {
            sql.append(" AND (title LIKE ? OR body LIKE ? OR category LIKE ?)")
            val q = "%$query%"; args.add(q); args.add(q); args.add(q)
        }
        sql.append(" ORDER BY id DESC")
        readableDatabase.rawQuery(sql.toString(), args.toTypedArray()).use { c ->
            while(c.moveToNext()) list.add(Note(c.getLong(0), c.getString(1), c.getString(2), c.getString(3), c.getString(4)))
        }
        return list
    }
    fun deleteNote(id: Long) { writableDatabase.delete("notes", "id=?", arrayOf(id.toString())) }
}

class MainActivity : Activity() {
    private lateinit var store: Store
    private lateinit var list: LinearLayout
    private lateinit var search: EditText
    private lateinit var categorySpinner: Spinner
    private var selectedCategory = "الكل"
    private var pendingNoteId: Long? = null
    private val pickCode = 2001

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        store = Store(this)
        buildUi()
        refresh()
    }

    private fun buildUi() {
        val root = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(18, 18, 18, 18); layoutDirection = View.LAYOUT_DIRECTION_RTL }
        val heading = TextView(this).apply { text = "ذاكرتي"; textSize = 28f; setTypeface(null, Typeface.BOLD); setTextColor(0xFF23483E.toInt()); gravity = Gravity.CENTER }
        root.addView(heading, lp(-1, -2))
        val subtitle = TextView(this).apply { text = "معلوماتك وملاحظاتك وملفاتك في مكان واحد"; textSize = 14f; gravity = Gravity.CENTER; setTextColor(0xFF66736E.toInt()) }
        root.addView(subtitle, lp(-1, -2).apply { bottomMargin = 14 })
        search = EditText(this).apply { hint = "ابحث عن كلمة أو معلومة..."; singleLine = true; textSize = 16f }
        root.addView(search, lp(-1, -2))
        categorySpinner = Spinner(this)
        root.addView(categorySpinner, lp(-1, -2))
        val buttons = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER; layoutDirection = View.LAYOUT_DIRECTION_RTL }
        val addNote = Button(this).apply { text = "+ إضافة معلومة"; setOnClickListener { showAddNote() } }
        val addCategory = Button(this).apply { text = "+ مجلد"; setOnClickListener { showAddCategory() } }
        buttons.addView(addNote, LinearLayout.LayoutParams(0, -2, 1f))
        buttons.addView(addCategory, LinearLayout.LayoutParams(0, -2, 1f))
        root.addView(buttons, lp(-1, -2))
        val label = TextView(this).apply { text = "المحفوظات"; textSize = 18f; setTypeface(null, Typeface.BOLD); setPadding(0, 14, 0, 8) }
        root.addView(label, lp(-1, -2))
        val scroll = ScrollView(this)
        list = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        scroll.addView(list)
        root.addView(scroll, LinearLayout.LayoutParams(-1, 0, 1f))
        setContentView(root)
        search.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) { refresh() }
            override fun afterTextChanged(s: Editable?) {}
        })
        categorySpinner.onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
            override fun onNothingSelected(parent: AdapterView<*>?) {}
            override fun onItemSelected(parent: AdapterView<*>?, view: View?, position: Int, id: Long) {
                selectedCategory = categorySpinner.selectedItem?.toString() ?: "الكل"; refresh()
            }
        }
        updateCategories()
    }

    private fun lp(w: Int, h: Int) = LinearLayout.LayoutParams(w, h).apply { bottomMargin = 8 }

    private fun updateCategories() {
        val values = listOf("الكل") + store.categories()
        categorySpinner.adapter = ArrayAdapter(this, android.R.layout.simple_spinner_dropdown_item, values)
        val index = values.indexOf(selectedCategory).coerceAtLeast(0)
        categorySpinner.setSelection(index)
    }

    private fun refresh() {
        if (!::list.isInitialized) return
        list.removeAllViews()
        val results = store.notes(search.text?.toString() ?: "", selectedCategory)
        if (results.isEmpty()) {
            list.addView(TextView(this).apply { text = "لا توجد معلومات محفوظة بعد."; gravity = Gravity.CENTER; setPadding(8, 30, 8, 30); textSize = 16f })
        }
        results.forEach { note ->
            val card = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(14, 12, 14, 12); setBackgroundColor(0xFFFFFFFF.toInt()); layoutDirection = View.LAYOUT_DIRECTION_RTL }
            val title = TextView(this).apply { text = note.title; textSize = 18f; setTypeface(null, Typeface.BOLD); setTextColor(0xFF23483E.toInt()) }
            val cat = TextView(this).apply { text = "المجلد: ${note.category}"; textSize = 12f; setTextColor(0xFF68756F.toInt()) }
            val body = TextView(this).apply { text = note.body; textSize = 15f; setPadding(0, 7, 0, 7) }
            card.addView(title); card.addView(cat); card.addView(body)
            val attached = note.attachments.split("\n").filter { it.isNotBlank() }
            if (attached.isNotEmpty()) {
                card.addView(TextView(this).apply { text = "المرفقات (${attached.size})"; setTypeface(null, Typeface.BOLD) })
                attached.forEach { raw ->
                    val uri = Uri.parse(raw)
                    val name = uri.lastPathSegment?.substringAfterLast('/') ?: "ملف مرفق"
                    val open = TextView(this).apply { text = "📎 $name — اضغط للفتح"; setTextColor(0xFF245E9A.toInt()); setPadding(0, 5, 0, 5); setOnClickListener { openUri(uri) } }
                    card.addView(open)
                }
            }
            val actions = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
            val attach = Button(this).apply { text = "إرفاق صورة/ملف"; setOnClickListener { pendingNoteId = note.id; chooseAttachment() } }
            val delete = Button(this).apply { text = "حذف"; setOnClickListener { AlertDialog.Builder(this@MainActivity).setMessage("هل تريد حذف هذه المعلومة؟").setPositiveButton("حذف") { _, _ -> store.deleteNote(note.id); refresh() }.setNegativeButton("إلغاء", null).show() } }
            actions.addView(attach, LinearLayout.LayoutParams(0, -2, 1f)); actions.addView(delete, LinearLayout.LayoutParams(0, -2, 1f))
            card.addView(actions)
            val outer = LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = 12 }
            list.addView(card, outer)
        }
    }

    private fun showAddCategory() {
        val input = EditText(this).apply { hint = "اسم المجلد" }
        AlertDialog.Builder(this).setTitle("إنشاء مجلد").setView(input)
            .setPositiveButton("حفظ") { _, _ ->
                val name = input.text.toString().trim()
                if (name.isNotEmpty()) {
                    if (store.addCategory(name)) { selectedCategory = name; updateCategories(); refresh() }
                    else Toast.makeText(this, "هذا المجلد موجود مسبقاً", Toast.LENGTH_SHORT).show()
                }
            }.setNegativeButton("إلغاء", null).show()
    }

    private fun showAddNote() {
        val wrap = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(18, 4, 18, 0); layoutDirection = View.LAYOUT_DIRECTION_RTL }
        val categories = store.categories()
        val spinner = Spinner(this).apply { adapter = ArrayAdapter(this@MainActivity, android.R.layout.simple_spinner_dropdown_item, categories) }
        if (selectedCategory != "الكل") spinner.setSelection(categories.indexOf(selectedCategory).coerceAtLeast(0))
        val title = EditText(this).apply { hint = "عنوان المعلومة"; textSize = 16f }
        val body = EditText(this).apply { hint = "اكتب التفاصيل هنا"; minLines = 4; gravity = Gravity.TOP; textSize = 15f }
        wrap.addView(TextView(this).apply { text = "المجلد" }); wrap.addView(spinner); wrap.addView(title); wrap.addView(body)
        AlertDialog.Builder(this).setTitle("إضافة معلومة").setView(wrap)
            .setPositiveButton("حفظ") { _, _ ->
                if (title.text.isNotBlank() || body.text.isNotBlank()) {
                    store.addNote(spinner.selectedItem.toString(), title.text.toString().ifBlank { "معلومة جديدة" }, body.text.toString(), "")
                    refresh()
                } else Toast.makeText(this, "اكتب عنواناً أو معلومة أولاً", Toast.LENGTH_SHORT).show()
            }.setNegativeButton("إلغاء", null).show()
    }

    private fun chooseAttachment() {
        val intent = Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
            addCategory(Intent.CATEGORY_OPENABLE)
            type = "*/*"
            putExtra(Intent.EXTRA_MIME_TYPES, arrayOf("image/*", "application/pdf", "application/msword", "application/vnd.openxmlformats-officedocument.wordprocessingml.document", "text/plain"))
        }
        startActivityForResult(intent, pickCode)
    }

    @Deprecated("Using activity result for broad Android compatibility")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode == pickCode && resultCode == RESULT_OK) {
            val uri = data?.data ?: return
            try { contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION) } catch (_: Exception) {}
            val id = pendingNoteId ?: return
            val old = store.notes().firstOrNull { it.id == id }?.attachments ?: ""
            store.updateAttachments(id, (old + "\n" + uri.toString()).trim())
            refresh()
        }
    }

    private fun openUri(uri: Uri) {
        try {
            val intent = Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(uri, contentResolver.getType(uri) ?: "*/*")
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            startActivity(intent)
        } catch (_: Exception) {
            Toast.makeText(this, "لا يوجد تطبيق مناسب لفتح هذا الملف", Toast.LENGTH_LONG).show()
        }
    }
}
