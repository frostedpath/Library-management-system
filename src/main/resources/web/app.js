const state = {
    today: "",
    books: [],
    filteredBooks: null,
    members: [],
    activeTransactions: [],
    overdueTransactions: []
};

let searchTimer = null;

document.addEventListener("DOMContentLoaded", () => {
    bindNavigation();
    bindForms();
    refreshState();
});

function bindNavigation() {
    document.querySelectorAll(".tab").forEach((tab) => {
        tab.addEventListener("click", () => switchTab(tab.dataset.tab));
    });
    document.querySelectorAll("[data-jump-tab]").forEach((card) => {
        card.addEventListener("click", () => switchTab(card.dataset.jumpTab));
    });
    document.querySelectorAll("[data-close-modal]").forEach((btn) => {
        btn.addEventListener("click", () => closeModal(btn.dataset.closeModal));
    });
    document.querySelectorAll(".modal-backdrop").forEach((backdrop) => {
        backdrop.addEventListener("click", (e) => {
            if (e.target === backdrop) closeModal(backdrop.id);
        });
    });
    document.addEventListener("keydown", (e) => {
        if (e.key === "Escape") {
            document.querySelectorAll(".modal-backdrop:not([hidden])").forEach((m) => closeModal(m.id));
        }
    });
}

function bindForms() {
    document.getElementById("open-add-book-btn").addEventListener("click", () => openBookModal("add"));
    document.getElementById("open-add-member-btn").addEventListener("click", () => openMemberModal());
    document.getElementById("open-borrow-btn").addEventListener("click", () => openBorrowModal());

    document.getElementById("book-search-form").addEventListener("submit", (e) => {
        e.preventDefault();
        runBookSearch();
    });
    document.getElementById("search-query").addEventListener("input", () => {
        clearTimeout(searchTimer);
        searchTimer = setTimeout(runBookSearch, 150);
    });
    document.getElementById("search-by").addEventListener("change", runBookSearch);
    document.getElementById("search-reset-btn").addEventListener("click", () => {
        document.getElementById("search-query").value = "";
        document.getElementById("search-by").value = "all";
        state.filteredBooks = null;
        renderBooks();
    });

    document.getElementById("book-form").addEventListener("submit", async (e) => {
        e.preventDefault();
        const mode = document.getElementById("book-mode").value;
        const payload = {
            isbn: document.getElementById("book-isbn").value,
            title: document.getElementById("book-title").value,
            author: document.getElementById("book-author").value,
            totalCopies: document.getElementById("book-copies").value
        };
        const url = mode === "edit" ? "/api/books/update" : "/api/books";
        const ok = await postAction(url, payload);
        if (ok) {
            closeModal("book-modal");
            await refreshState();
        }
    });

    document.getElementById("member-form").addEventListener("submit", async (e) => {
        e.preventDefault();
        const ok = await postAction("/api/members", {
            memberId: document.getElementById("member-id").value,
            name: document.getElementById("member-name").value,
            email: document.getElementById("member-email").value
        });
        if (ok) {
            closeModal("member-modal");
            await refreshState();
        }
    });

    document.getElementById("inline-borrow-form").addEventListener("submit", async (e) => {
        e.preventDefault();
        const ok = await postAction("/api/borrow", {
            memberId: document.getElementById("inline-borrow-member").value,
            isbn: document.getElementById("inline-borrow-book").value
        });
        if (ok) await refreshState();
    });

    document.getElementById("modal-borrow-form").addEventListener("submit", async (e) => {
        e.preventDefault();
        const ok = await postAction("/api/borrow", {
            memberId: document.getElementById("modal-borrow-member").value,
            isbn: document.getElementById("modal-borrow-book").value
        });
        if (ok) {
            closeModal("borrow-modal");
            await refreshState();
        }
    });

    document.getElementById("circulation-member-filter").addEventListener("change", renderCirculation);
}

function switchTab(tabName) {
    document.querySelectorAll(".tab").forEach((tab) => {
        const active = tab.dataset.tab === tabName;
        tab.classList.toggle("active", active);
        tab.setAttribute("aria-selected", active ? "true" : "false");
    });
    document.querySelectorAll(".panel").forEach((panel) => {
        panel.classList.toggle("active", panel.id === `panel-${tabName}`);
    });
}

async function refreshState() {
    try {
        const res = await fetch("/api/state");
        const data = await res.json();
        if (!res.ok) throw new Error(data.error || "Failed to load state.");

        state.today = data.today;
        state.books = data.books;
        state.members = data.members;
        state.activeTransactions = data.activeTransactions;
        state.overdueTransactions = data.overdueTransactions;

        renderStats(data.stats);
        if (document.getElementById("search-query").value.trim()) {
            await runBookSearch();
        } else {
            state.filteredBooks = null;
            renderBooks();
        }
        renderMembers();
        populateBorrowDropdowns();
        renderCirculation();
        renderOverdue();
    } catch (err) {
        showToast(err.message, "error");
    }
}

async function runBookSearch() {
    const q = document.getElementById("search-query").value.trim();
    const by = document.getElementById("search-by").value;
    if (!q) {
        state.filteredBooks = null;
        renderBooks();
        return;
    }
    try {
        const res = await fetch(`/api/books?by=${encodeURIComponent(by)}&q=${encodeURIComponent(q)}`);
        const data = await res.json();
        if (!res.ok) throw new Error(data.error || "Search failed.");
        state.filteredBooks = data.books;
        renderBooks();
    } catch (err) {
        showToast(err.message, "error");
    }
}

function renderStats(stats) {
    document.getElementById("stat-books").textContent = stats.totalTitles;
    document.getElementById("stat-copies").textContent = `${stats.availableCopies} / ${stats.totalCopies} copies available`;
    document.getElementById("stat-members").textContent = stats.totalMembers;
    document.getElementById("stat-active").textContent = stats.activeBorrows;
    document.getElementById("stat-overdue").textContent = stats.overdueCount;
    document.getElementById("stat-fines").textContent = `₹${stats.totalAccruedFines} accrued fines`;

    document.getElementById("stat-overdue-card").classList.toggle("has-overdue", stats.overdueCount > 0);
    const badge = document.getElementById("overdue-badge");
    badge.textContent = stats.overdueCount;
    badge.classList.toggle("alert", stats.overdueCount > 0);
    document.getElementById("overdue-as-of").textContent = `As of ${state.today} (₹2/day after 14 days)`;
}

function renderBooks() {
    const tbody = document.getElementById("books-tbody");
    const books = state.filteredBooks ?? state.books;
    if (books.length === 0) {
        tbody.innerHTML = `<tr><td colspan="5" class="empty-cell">No matching books found.</td></tr>`;
        return;
    }

    tbody.innerHTML = books.map((b) => {
        const pillClass = b.available ? "pill-ok" : "pill-danger";
        const pillText = b.available
            ? `${b.availableCopies} / ${b.totalCopies} available`
            : `Unavailable (0 / ${b.totalCopies})`;
        return `
            <tr>
                <td class="mono">${escapeHtml(b.isbn)}</td>
                <td><strong>${escapeHtml(b.title)}</strong></td>
                <td>${escapeHtml(b.author)}</td>
                <td><span class="pill ${pillClass}">${pillText}</span></td>
                <td>
                    <div class="row-actions">
                        <button class="btn btn-secondary btn-sm" data-borrow-isbn="${escapeAttr(b.isbn)}">Borrow</button>
                        <button class="btn btn-secondary btn-sm" data-edit-isbn="${escapeAttr(b.isbn)}">Edit</button>
                        <button class="btn btn-danger btn-sm" data-delete-isbn="${escapeAttr(b.isbn)}">Remove</button>
                    </div>
                </td>
            </tr>`;
    }).join("");

    tbody.querySelectorAll("[data-borrow-isbn]").forEach((btn) => {
        btn.addEventListener("click", () => openBorrowModal(null, btn.dataset.borrowIsbn));
    });
    tbody.querySelectorAll("[data-edit-isbn]").forEach((btn) => {
        btn.addEventListener("click", () => {
            const book = state.books.find((item) => item.isbn === btn.dataset.editIsbn);
            if (book) openBookModal("edit", book);
        });
    });
    tbody.querySelectorAll("[data-delete-isbn]").forEach((btn) => {
        btn.addEventListener("click", async () => {
            if (!confirm(`Remove book ${btn.dataset.deleteIsbn}?`)) return;
            if (await postAction("/api/books/delete", { isbn: btn.dataset.deleteIsbn })) {
                await refreshState();
            }
        });
    });
}

function renderMembers() {
    const tbody = document.getElementById("members-tbody");
    if (state.members.length === 0) {
        tbody.innerHTML = `<tr><td colspan="6" class="empty-cell">No registered members yet.</td></tr>`;
        return;
    }

    tbody.innerHTML = state.members.map((m) => {
        const atLimit = m.activeBorrowCount >= m.maxBorrowLimit;
        const pillClass = atLimit ? "pill-warn" : "pill-ok";
        return `
            <tr>
                <td class="mono">${escapeHtml(m.memberId)}</td>
                <td><strong>${escapeHtml(m.name)}</strong></td>
                <td>${escapeHtml(m.email)}</td>
                <td>${escapeHtml(m.membershipDate)}</td>
                <td><span class="pill ${pillClass}">${m.activeBorrowCount} / ${m.maxBorrowLimit}</span></td>
                <td>
                    <div class="row-actions">
                        <button class="btn btn-secondary btn-sm" data-view-member="${escapeAttr(m.memberId)}">View Borrowed</button>
                        <button class="btn btn-secondary btn-sm" data-borrow-member="${escapeAttr(m.memberId)}">Borrow</button>
                        <button class="btn btn-danger btn-sm" data-delete-member="${escapeAttr(m.memberId)}">Remove</button>
                    </div>
                </td>
            </tr>`;
    }).join("");

    tbody.querySelectorAll("[data-view-member]").forEach((btn) => {
        btn.addEventListener("click", () => {
            document.getElementById("circulation-member-filter").value = btn.dataset.viewMember;
            renderCirculation();
            switchTab("circulation");
        });
    });
    tbody.querySelectorAll("[data-borrow-member]").forEach((btn) => {
        btn.addEventListener("click", () => openBorrowModal(btn.dataset.borrowMember, null));
    });
    tbody.querySelectorAll("[data-delete-member]").forEach((btn) => {
        btn.addEventListener("click", async () => {
            if (!confirm(`Remove member ${btn.dataset.deleteMember}?`)) return;
            if (await postAction("/api/members/delete", { memberId: btn.dataset.deleteMember })) {
                await refreshState();
            }
        });
    });
}

function populateBorrowDropdowns() {
    const memberOptions = state.members.map((m) =>
        `<option value="${escapeAttr(m.memberId)}">${escapeHtml(m.memberId)} — ${escapeHtml(m.name)} (${m.activeBorrowCount}/${m.maxBorrowLimit})</option>`
    ).join("");
    const bookOptions = state.books.map((b) =>
        `<option value="${escapeAttr(b.isbn)}">${escapeHtml(b.title)} (${escapeHtml(b.isbn)}) — ${b.availableCopies}/${b.totalCopies} avail</option>`
    ).join("");

    ["inline-borrow-member", "modal-borrow-member"].forEach((id) => {
        const el = document.getElementById(id);
        const prev = el.value;
        el.innerHTML = memberOptions || `<option value="">No members registered</option>`;
        if (prev && state.members.some((m) => m.memberId === prev)) el.value = prev;
    });
    ["inline-borrow-book", "modal-borrow-book"].forEach((id) => {
        const el = document.getElementById(id);
        const prev = el.value;
        el.innerHTML = bookOptions || `<option value="">No books in catalog</option>`;
        if (prev && state.books.some((b) => b.isbn === prev)) el.value = prev;
    });

    const filter = document.getElementById("circulation-member-filter");
    const prevFilter = filter.value;
    filter.innerHTML = `<option value="">All Members</option>` + state.members.map((m) =>
        `<option value="${escapeAttr(m.memberId)}">${escapeHtml(m.memberId)} — ${escapeHtml(m.name)}</option>`
    ).join("");
    if (prevFilter && state.members.some((m) => m.memberId === prevFilter)) {
        filter.value = prevFilter;
    }
}

function renderCirculation() {
    const tbody = document.getElementById("circulation-tbody");
    const memberFilter = document.getElementById("circulation-member-filter").value;
    const rows = memberFilter
        ? state.activeTransactions.filter((tx) => tx.memberId === memberFilter)
        : state.activeTransactions;

    if (rows.length === 0) {
        tbody.innerHTML = `<tr><td colspan="7" class="empty-cell">No active borrowed books${memberFilter ? " for this member" : ""}.</td></tr>`;
        return;
    }

    tbody.innerHTML = rows.map((tx) => {
        const statusPill = tx.overdue
            ? `<span class="pill pill-danger">Overdue ${tx.overdueDays}d (₹${tx.accruedFine})</span>`
            : `<span class="pill pill-ok">On time</span>`;
        return `
            <tr>
                <td class="mono">${escapeHtml(tx.transactionId)}</td>
                <td><strong>${escapeHtml(tx.bookTitle)}</strong><div class="muted mono">${escapeHtml(tx.bookIsbn)}</div></td>
                <td>${escapeHtml(tx.memberName)}<div class="muted mono">${escapeHtml(tx.memberId)}</div></td>
                <td>${escapeHtml(tx.borrowDate)}</td>
                <td>${escapeHtml(tx.dueDate)}</td>
                <td>${statusPill}</td>
                <td><button class="btn btn-primary btn-sm" data-return-member="${escapeAttr(tx.memberId)}" data-return-isbn="${escapeAttr(tx.bookIsbn)}">Return</button></td>
            </tr>`;
    }).join("");

    attachReturnHandlers(tbody);
}

function renderOverdue() {
    const tbody = document.getElementById("overdue-tbody");
    if (state.overdueTransactions.length === 0) {
        tbody.innerHTML = `<tr><td colspan="8" class="empty-cell">No overdue books right now.</td></tr>`;
        return;
    }

    tbody.innerHTML = state.overdueTransactions.map((tx) => `
        <tr>
            <td class="mono">${escapeHtml(tx.transactionId)}</td>
            <td><strong>${escapeHtml(tx.bookTitle)}</strong><div class="muted mono">${escapeHtml(tx.bookIsbn)}</div></td>
            <td>${escapeHtml(tx.memberName)}<div class="muted mono">${escapeHtml(tx.memberId)}</div></td>
            <td>${escapeHtml(tx.borrowDate)}</td>
            <td>${escapeHtml(tx.dueDate)}</td>
            <td><span class="pill pill-danger">${tx.overdueDays} day(s)</span></td>
            <td><strong>₹${tx.accruedFine}</strong></td>
            <td><button class="btn btn-primary btn-sm" data-return-member="${escapeAttr(tx.memberId)}" data-return-isbn="${escapeAttr(tx.bookIsbn)}">Return Now</button></td>
        </tr>`).join("");

    attachReturnHandlers(tbody);
}

function attachReturnHandlers(container) {
    container.querySelectorAll("[data-return-member]").forEach((btn) => {
        btn.addEventListener("click", async () => {
            if (await postAction("/api/return", {
                memberId: btn.dataset.returnMember,
                isbn: btn.dataset.returnIsbn
            })) {
                await refreshState();
            }
        });
    });
}

function openBookModal(mode, book = null) {
    document.getElementById("book-mode").value = mode;
    document.getElementById("book-modal-title").textContent = mode === "edit" ? "Update Book" : "Add Book";
    document.getElementById("book-submit-btn").textContent = mode === "edit" ? "Update Book" : "Add Book";

    const isbnInput = document.getElementById("book-isbn");
    isbnInput.readOnly = mode === "edit";
    isbnInput.value = book ? book.isbn : "";
    document.getElementById("book-title").value = book ? book.title : "";
    document.getElementById("book-author").value = book ? book.author : "";
    document.getElementById("book-copies").value = book ? book.totalCopies : 1;
    openModal("book-modal", mode === "edit" ? "book-title" : "book-isbn");
}

function openMemberModal() {
    document.getElementById("member-form").reset();
    openModal("member-modal", "member-id");
}

function openBorrowModal(memberId = null, isbn = null) {
    if (memberId) document.getElementById("modal-borrow-member").value = memberId;
    if (isbn) document.getElementById("modal-borrow-book").value = isbn;
    openModal("borrow-modal", "modal-borrow-member");
}

function openModal(id, focusId) {
    document.getElementById(id).hidden = false;
    if (focusId) {
        const el = document.getElementById(focusId);
        if (el) el.focus();
    }
}

function closeModal(id) {
    document.getElementById(id).hidden = true;
}

async function postAction(url, fields) {
    try {
        const body = new URLSearchParams(fields);
        const res = await fetch(url, {
            method: "POST",
            headers: { "Content-Type": "application/x-www-form-urlencoded;charset=UTF-8" },
            body: body.toString()
        });
        const data = await res.json();
        if (!res.ok) {
            showToast(data.error || "Request failed.", "error");
            return false;
        }
        if (data.message) showToast(data.message, "success");
        return true;
    } catch (err) {
        showToast("Network error: " + err.message, "error");
        return false;
    }
}

function showToast(message, type = "success") {
    const region = document.getElementById("toast-region");
    const toast = document.createElement("div");
    toast.className = `toast ${type}`;
    toast.textContent = message;
    region.appendChild(toast);
    setTimeout(() => toast.remove(), 4200);
}

function escapeHtml(str) {
    return String(str ?? "")
        .replace(/&/g, "&amp;")
        .replace(/</g, "&lt;")
        .replace(/>/g, "&gt;")
        .replace(/"/g, "&quot;")
        .replace(/'/g, "&#39;");
}

function escapeAttr(str) {
    return escapeHtml(str);
}
