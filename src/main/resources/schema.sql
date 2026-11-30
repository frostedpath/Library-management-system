-- Library Management System Database Schema (SQLite)

-- 1. Books catalog table
CREATE TABLE IF NOT EXISTS books (
    isbn VARCHAR(50) PRIMARY KEY,
    title VARCHAR(255) NOT NULL,
    author VARCHAR(255) NOT NULL,
    total_copies INT NOT NULL CHECK(total_copies >= 1),
    available_copies INT NOT NULL CHECK(available_copies >= 0 AND available_copies <= total_copies)
);

-- 2. Registered library members (borrowers) table
CREATE TABLE IF NOT EXISTS members (
    member_id VARCHAR(50) PRIMARY KEY,
    name VARCHAR(255) NOT NULL,
    email VARCHAR(255) NOT NULL,
    membership_date VARCHAR(20) NOT NULL
);

-- 3. Circulation transactions table tracking which books borrowers borrow
CREATE TABLE IF NOT EXISTS transactions (
    transaction_id VARCHAR(50) PRIMARY KEY,
    book_isbn VARCHAR(50) NOT NULL,
    member_id VARCHAR(50) NOT NULL,
    borrow_date VARCHAR(20) NOT NULL,
    due_date VARCHAR(20) NOT NULL,
    return_date VARCHAR(20),
    fine_amount BIGINT NOT NULL DEFAULT 0 CHECK(fine_amount >= 0),
    FOREIGN KEY (book_isbn) REFERENCES books(isbn) ON DELETE RESTRICT ON UPDATE CASCADE,
    FOREIGN KEY (member_id) REFERENCES members(member_id) ON DELETE RESTRICT ON UPDATE CASCADE
);

-- Indexes for fast searches and lookups
CREATE INDEX IF NOT EXISTS idx_books_title ON books(title);
CREATE INDEX IF NOT EXISTS idx_books_author ON books(author);
CREATE INDEX IF NOT EXISTS idx_transactions_member ON transactions(member_id);
CREATE INDEX IF NOT EXISTS idx_transactions_book ON transactions(book_isbn);
CREATE INDEX IF NOT EXISTS idx_transactions_due_date ON transactions(due_date);

-- View joining borrowers and the books they have borrowed
CREATE VIEW IF NOT EXISTS v_borrower_books AS
SELECT 
    t.transaction_id,
    m.member_id,
    m.name AS member_name,
    m.email AS member_email,
    b.isbn AS book_isbn,
    b.title AS book_title,
    b.author AS book_author,
    t.borrow_date,
    t.due_date,
    t.return_date,
    t.fine_amount,
    CASE WHEN t.return_date IS NULL THEN 1 ELSE 0 END AS is_active
FROM transactions t
JOIN members m ON t.member_id = m.member_id
JOIN books b ON t.book_isbn = b.isbn;
