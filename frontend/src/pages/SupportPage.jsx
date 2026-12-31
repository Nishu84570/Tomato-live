import ReactMarkdown from "react-markdown";
import remarkGfm from "remark-gfm";
import {
    useCallback,
    useEffect,
    useRef,
    useState,
} from "react";

import { Link } from "react-router-dom";

import {
    ArrowUp,
    ArrowUpRight,
    Sparkles,
    Plus,
    MessageSquare,
    Trash2,
    Copy,
    Check,
    RotateCcw,
    Database,
    PanelLeft,
    X,
    LoaderCircle,
    AlertCircle,
    Calculator,
    ChevronDown,
} from "lucide-react";

import { useAuth } from "../context/AuthContext";

import api, {
    getApiError,
} from "../api/client";

import "../styles/pages/SupportPage.css";


async function historyRequest(payload, signal) {

    const { data } = await api.post(

        "/support/ask",

        payload,

        {

            params: {
                mode: "history",
            },

            signal,

        }
    );


    return data;
}


function getStoredSelection(key) {

    try {

        return localStorage.getItem(key) || null;

    } catch {

        return null;
    }
}


function storeSelection(key, value) {

    try {

        if (value) {

            localStorage.setItem(key, value);

        } else {

            localStorage.removeItem(key);
        }

    } catch {

        // Storage is optional.
    }
}


function formatTime(value) {

    if (!value) {
        return "";
    }

    return new Date(value).toLocaleTimeString(

        "en-IN",

        {
            hour: "numeric",
            minute: "2-digit",
        }
    );
}


function getHistoryGroup(value) {

    const date = new Date(value);

    const today = new Date();

    const yesterday = new Date();

    yesterday.setDate(
        yesterday.getDate() - 1
    );


    if (date.toDateString() === today.toDateString()) {

        return "Today";
    }


    if (date.toDateString() === yesterday.toDateString()) {

        return "Yesterday";
    }


    return "Previous conversations";
}


// ==========================================
// CHAT MESSAGE
// ==========================================

function ChatMessage({

    message,

    onExplainAgain,

    busy,

    last,

}) {

    const [copied, setCopied] =
        useState(false);


    const assistant =
        message.role === "assistant";


    async function copy() {

        try {

            await navigator.clipboard.writeText(
                message.text
            );

            setCopied(true);

        } catch {

            setCopied(false);
        }
    }


    useEffect(() => {

        if (!copied) {
            return;
        }

        const timer = setTimeout(

            () => setCopied(false),

            1500
        );

        return () => clearTimeout(timer);

    }, [copied]);


    return (

        <article

            className={`ta-message ${
                assistant
                    ? "ta-assistant"
                    : "ta-user"
            }`}

        >

            {assistant && (

                <div className="ta-message-avatar">

                    <Sparkles size={19} />

                </div>

            )}


            <div className="ta-message-content">

                <div className="ta-message-meta">

                    <strong>

                        {assistant
                            ? "Tomato AI"
                            : "You"
                        }

                    </strong>

                    <span>

                        {formatTime(message.createdAt)}

                    </span>

                </div>


                <div className={`ta-message-text ${assistant ? "ta-markdown" : ""}`}>

    {assistant ? (

        <ReactMarkdown
            remarkPlugins={[remarkGfm]}
            skipHtml
            disallowedElements={["img"]}
            components={{
                a: ({ href, children }) => (
                    <a
                        href={href}
                        target="_blank"
                        rel="noopener noreferrer"
                    >
                        {children}
                    </a>
                ),
                table: ({ children }) => (
                    <div className="ta-markdown-table">
                        <table>{children}</table>
                    </div>
                ),
            }}
        >
            {message.text}
        </ReactMarkdown>

    ) : message.text}

</div>


                {assistant && (

                    <div className="ta-message-footer">

                        {(

                            message.source === "LIVE_DATA"

                            ||

                            message.source === "GEMINI_QUIZ"

                        ) && (

                            <span className="ta-source ta-live-source">

                                <Database size={12} />

                                {message.source === "GEMINI_QUIZ"

                                    ? "Verified quiz context"

                                    : "Live account data"
                                }

                            </span>

                        )}


                        {message.source === "CALCULATED" && (

                            <span className="ta-source">

                                <Calculator size={13} />

                                Calculated

                            </span>

                        )}


                        {message.orderId && (

                            <Link

                                className="ta-related-link"

                                to={`/orders/${message.orderId}/track`}

                            >

                                Track order

                                <ArrowUpRight size={13} />

                            </Link>

                        )}


                        {message.topic === "WALLET" && (

                            <Link

                                className="ta-related-link"

                                to="/wallet"

                            >

                                My Wallet

                                <ArrowUpRight size={13} />

                            </Link>

                        )}


                        {message.topic === "ORDERS" && (

                            <Link

                                className="ta-related-link"

                                to="/orders"

                            >

                                My Orders

                                <ArrowUpRight size={13} />

                            </Link>

                        )}


                        <div className="ta-message-actions">

                            <button

                                type="button"

                                title="Copy answer"

                                aria-label="Copy answer"

                                onClick={copy}

                            >

                                {copied

                                    ? <Check size={15} />

                                    : <Copy size={15} />

                                }

                            </button>


                            {last && (

                                <button

                                    type="button"

                                    title="Explain differently"

                                    aria-label="Explain differently"

                                    disabled={busy}

                                    onClick={() =>

                                        onExplainAgain(

                                            "Explain your previous answer using a simpler example and a different approach."

                                        )
                                    }

                                >

                                    <RotateCcw size={15} />

                                </button>

                            )}

                        </div>

                    </div>

                )}

            </div>

        </article>

    );
}


// ==========================================
// CHAT SIDEBAR
// ==========================================

function ChatSidebar({

    conversations,

    activeId,

    onSelect,

    onNewChat,

    onDelete,

    onClose,

    onLoadMore,

    hasMore,

    loading,

    busy,

    visible,

}) {

    const groups = {};

    for (const chat of conversations) {

        const group = getHistoryGroup(
            chat.updatedAt
        );

        if (!groups[group]) {

            groups[group] = [];
        }

        groups[group].push(chat);
    }


    return (

        <aside

            className={`ta-sidebar ${
                visible
                    ? "ta-sidebar-visible"
                    : ""
            }`}

        >

            <div className="ta-sidebar-top">

                <button

                    type="button"

                    className="ta-new-chat"

                    onClick={onNewChat}

                    disabled={busy}

                >

                    <Plus size={20} />

                    New chat

                </button>


                <button

                    type="button"

                    className="ta-sidebar-close"

                    onClick={onClose}

                    aria-label="Close history"

                >

                    <X size={19} />

                </button>

            </div>


            <h2 className="ta-history-heading">

                Chat history

            </h2>


            <div className="ta-history-list">

                {loading && conversations.length === 0 && (

                    <div className="ta-sidebar-empty">

                        <LoaderCircle

                            size={18}

                            className="ta-spin"

                        />

                        Loading conversations...

                    </div>

                )}


                {!loading && conversations.length === 0 && (

                    <div className="ta-sidebar-empty">

                        <MessageSquare size={23} />

                        No conversations yet

                    </div>

                )}


                {Object.entries(groups).map(

                    ([group, chats]) => (

                        <div

                            className="ta-history-group"

                            key={group}

                        >

                            <div className="ta-history-date">

                                {group}

                            </div>


                            {chats.map(chat => (

                                <div

                                    key={chat.id}

                                    className={`ta-history-item ${
                                        activeId === chat.id

                                            ? "ta-history-active"

                                            : ""
                                    }`}

                                >

                                    <button

                                        type="button"

                                        className="ta-history-select"

                                        disabled={busy}

                                        title={chat.title}

                                        onClick={() =>

                                            onSelect(chat)
                                        }

                                    >

                                        <MessageSquare size={16} />

                                        <span>{chat.title}</span>

                                    </button>


                                    <button

                                        type="button"

                                        className="ta-history-delete"

                                        title="Delete chat"

                                        aria-label={`Delete ${chat.title}`}

                                        disabled={busy}

                                        onClick={() =>

                                            onDelete(chat)
                                        }

                                    >

                                        <Trash2 size={15} />

                                    </button>

                                </div>

                            ))}

                        </div>

                    )

                )}


                {hasMore && (

                    <button

                        type="button"

                        className="ta-load-more"

                        disabled={loading}

                        onClick={onLoadMore}

                    >

                        <ChevronDown size={15} />

                        Load more chats

                    </button>

                )}

            </div>

        </aside>

    );
}


// ==========================================
// DELETE CONFIRMATION
// ==========================================

function DeleteChatModal({

    conversation,

    loading,

    onConfirm,

    onCancel,

}) {

    if (!conversation) {

        return null;
    }


    return (

        <div

            className="ta-modal-backdrop"

            onClick={loading ? undefined : onCancel}

        >

            <section

                className="ta-delete-modal"

                role="dialog"

                aria-modal="true"

                aria-label="Delete conversation"

                onClick={event =>

                    event.stopPropagation()
                }

            >

                <div className="ta-delete-icon">

                    <Trash2 size={28} />

                </div>


                <h2>Delete conversation?</h2>


                <p>

                    This will permanently delete

                    “{conversation.title}” and its messages.

                </p>


                <div className="ta-modal-actions">

                    <button

                        type="button"

                        disabled={loading}

                        onClick={onCancel}

                    >

                        Cancel

                    </button>


                    <button

                        type="button"

                        className="ta-confirm-delete"

                        disabled={loading}

                        onClick={onConfirm}

                    >

                        {loading

                            ? "Deleting..."

                            : "Delete chat"
                        }

                    </button>

                </div>

            </section>

        </div>

    );
}


// ==========================================
// MAIN CHAT WORKSPACE
// ==========================================

function AssistantWorkspace({ user }) {

    const selectionKey =

        `tomato_active_conversation:${user.id}`;


    const [conversations, setConversations] =
        useState([]);


    const [activeId, setActiveId] =
        useState(null);


    const [activeTitle, setActiveTitle] =
        useState("");


    const [messages, setMessages] =
        useState([]);


    const [question, setQuestion] =
        useState("");


    const [busy, setBusy] =
        useState(false);


    const [loadingChat, setLoadingChat] =
        useState(false);


    const [loadingHistory, setLoadingHistory] =
        useState(false);


    const [historyPage, setHistoryPage] =
        useState(0);


    const [hasMoreHistory, setHasMoreHistory] =
        useState(false);


    const [hasMoreMessages, setHasMoreMessages] =
        useState(false);


    const [desktopHistoryHidden, setDesktopHistoryHidden] =
        useState(false);

    const [sidebarVisible, setSidebarVisible] =
        useState(false);


    const [deleteTarget, setDeleteTarget] =
        useState(null);


    const [deleting, setDeleting] =
        useState(false);


    const [error, setError] =
        useState("");


    const feedRef = useRef(null);

    const inputRef = useRef(null);

    const sendRef = useRef(null);

    const loadRef = useRef(null);

    const activeRef = useRef(null);

    const mountedRef = useRef(false);

    const preserveScrollRef = useRef(null);


    const refreshHistory = useCallback(async (

        page = 0

    ) => {

        if (!mountedRef.current) {
            return;
        }

        setLoadingHistory(true);


        try {

            const result = await historyRequest({

                action: "LIST",

                page,

            });


            if (!mountedRef.current) {
                return;
            }


            setConversations(previous => {

                if (page === 0) {

                    return result.conversations || [];
                }


                const merged = new Map(

                    previous.map(chat => [

                        chat.id,

                        chat,

                    ])
                );


                for (const chat of result.conversations || []) {

                    merged.set(chat.id, chat);
                }


                return Array.from(merged.values());
            });


            setHistoryPage(page);

            setHasMoreHistory(
                Boolean(result.hasMore)
            );

        } catch (exception) {

            if (mountedRef.current) {

                setError(

                    getApiError(exception)

                    || "Unable to load chat history."
                );
            }

        } finally {

            if (mountedRef.current) {

                setLoadingHistory(false);
            }
        }

    }, []);


    const loadConversation = useCallback(async (

        conversationId

    ) => {

        loadRef.current?.abort();


        const controller =
            new AbortController();


        loadRef.current = controller;


        activeRef.current = conversationId;

        setActiveId(conversationId);

        setMessages([]);

        setQuestion("");

        setError("");

        setHasMoreMessages(false);

        setLoadingChat(true);

        setSidebarVisible(false);


        try {

            const result = await historyRequest(

                {

                    action: "LOAD",

                    conversationId,

                },

                controller.signal
            );


            if (

                controller.signal.aborted

                ||

                !mountedRef.current

            ) {

                return;
            }


            setActiveTitle(
                result.conversation.title
            );


            setMessages(result.messages || []);


            setHasMoreMessages(
                Boolean(result.hasMore)
            );


            storeSelection(

                selectionKey,

                conversationId
            );

        } catch (exception) {

            if (!controller.signal.aborted) {

                setError(

                    getApiError(exception)

                    || "Unable to open conversation."
                );
            }

        } finally {

            if (loadRef.current === controller) {

                loadRef.current = null;

                setLoadingChat(false);
            }
        }

    }, [selectionKey]);


    // INITIAL LOAD

    useEffect(() => {

        mountedRef.current = true;


        refreshHistory(0);


        const selected =

            getStoredSelection(selectionKey);


        if (selected) {

            loadConversation(selected);
        }


        return () => {

            mountedRef.current = false;

            loadRef.current?.abort();

            sendRef.current?.abort();
        };

    }, [

        selectionKey,

        refreshHistory,

        loadConversation,

    ]);


    // SCROLL CONTROL

    useEffect(() => {

        const feed = feedRef.current;


        if (!feed) {
            return;
        }


        if (preserveScrollRef.current !== null) {

            feed.scrollTop =

                feed.scrollHeight

                - preserveScrollRef.current;


            preserveScrollRef.current = null;

            return;
        }


        feed.scrollTop = feed.scrollHeight;

    }, [messages, busy, loadingChat]);


    // NEW CONVERSATION

    function newChat() {

        if (sendRef.current) {
            return;
        }


        loadRef.current?.abort();

        loadRef.current = null;


        activeRef.current = null;

        setActiveId(null);

        setActiveTitle("");

        setMessages([]);

        setQuestion("");

        setError("");

        setLoadingChat(false);

        setHasMoreMessages(false);

        setSidebarVisible(false);


        storeSelection(selectionKey, null);


        inputRef.current?.focus();
    }


    // SEND MESSAGE

    async function sendMessage(value) {

        const text = value.trim();


        if (

            !text

            ||

            sendRef.current

            ||

            loadingChat

        ) {

            return;
        }


        const controller =
            new AbortController();


        sendRef.current = controller;

        setBusy(true);

        setQuestion("");

        setError("");


        let conversationId =
            activeRef.current;


        try {

            if (!conversationId) {

                const chat = await historyRequest(

                    {

                        action: "CREATE",

                        title: text,

                    },

                    controller.signal
                );


                if (controller.signal.aborted) {
                    return;
                }


                conversationId = chat.id;


                activeRef.current = conversationId;

                setActiveId(conversationId);

                setActiveTitle(chat.title);


                storeSelection(

                    selectionKey,

                    conversationId
                );


                setConversations(previous => [

                    chat,

                    ...previous.filter(

                        item => item.id !== chat.id
                    ),

                ]);
            }


            const temporaryId = `pending-${Date.now()}`;


            setMessages(previous => [

                ...previous,

                {

                    id: temporaryId,

                    role: "user",

                    text,

                    createdAt:
                        new Date().toISOString(),

                },

            ]);


            const { data } = await api.post(

                "/support/ask",

                {

                    conversationId,

                    question: text,

                },

                {

                    params: {
                        mode: "chat",
                    },

                    timeout: 90000,

                    signal: controller.signal,

                }
            );


            if (

                controller.signal.aborted

                ||

                !mountedRef.current

            ) {

                return;
            }


            if (!data.userMessage || !data.assistantMessage) {

                throw new Error(
                    "Invalid conversation response."
                );
            }


            setMessages(previous => [

                ...previous.filter(

                    message => message.id !== temporaryId
                ),

                data.userMessage,

                data.assistantMessage,

            ]);


            await refreshHistory(0);

        } catch (exception) {

            if (

                !controller.signal.aborted

                &&

                mountedRef.current

            ) {

                const errorMessage =

                    getApiError(exception)

                    || "Unable to receive an AI response.";


                if (conversationId) {

                    await loadConversation(conversationId);
                }


                setError(errorMessage);

                setQuestion(text);
            }

        } finally {

            if (sendRef.current === controller) {

                sendRef.current = null;

                if (mountedRef.current) {

                    setBusy(false);
                }
            }
        }
    }


    // LOAD OLDER MESSAGES

    async function loadOlderMessages() {

        if (

            !activeId

            ||

            !messages.length

            ||

            loadingChat

            ||

            busy

        ) {

            return;
        }


        setLoadingChat(true);


        try {

            const result = await historyRequest({

                action: "LOAD",

                conversationId: activeId,

                beforeId: messages[0].id,

            });


            if (activeRef.current !== activeId) {

                return;
            }


            const feed = feedRef.current;


            if (feed) {

                preserveScrollRef.current =

                    feed.scrollHeight - feed.scrollTop;
            }


            setMessages(previous => [

                ...(result.messages || []),

                ...previous,

            ]);


            setHasMoreMessages(
                Boolean(result.hasMore)
            );

        } catch (exception) {

            setError(

                getApiError(exception)

                || "Unable to load older messages."
            );

        } finally {

            setLoadingChat(false);
        }
    }


    // DELETE CONVERSATION

    async function deleteConversation() {

        if (!deleteTarget || deleting) {

            return;
        }


        setDeleting(true);


        try {

            await historyRequest({

                action: "DELETE",

                conversationId: deleteTarget.id,

            });


            if (activeRef.current === deleteTarget.id) {

                newChat();
            }


            setConversations(previous =>

                previous.filter(

                    chat => chat.id !== deleteTarget.id
                )
            );


            setDeleteTarget(null);


            await refreshHistory(0);

        } catch (exception) {

            setError(

                getApiError(exception)

                || "Unable to delete conversation."
            );

            setDeleteTarget(null);

        } finally {

            setDeleting(false);
        }
    }


    return (

        <main className="ta-page">

            <div className={`ta-workspace ${desktopHistoryHidden ? "ta-history-collapsed" : ""}`}>

                {sidebarVisible && (

                    <button

                        type="button"

                        className="ta-mobile-backdrop"

                        aria-label="Close chat history"

                        onClick={() =>

                            setSidebarVisible(false)
                        }

                    />

                )}


                <ChatSidebar

                    conversations={conversations}

                    activeId={activeId}

                    visible={sidebarVisible}

                    loading={loadingHistory}

                    busy={busy || loadingChat || deleting}

                    hasMore={hasMoreHistory}

                    onNewChat={newChat}

                    onSelect={chat =>

                        loadConversation(chat.id)
                    }

                    onDelete={setDeleteTarget}

                    onClose={() =>

                        setSidebarVisible(false)
                    }

                    onLoadMore={() =>

                        refreshHistory(historyPage + 1)
                    }

                />


                <section className="ta-chat">

                    <header className="ta-header">

                        <div className="ta-header-left">

                            <button

                                type="button"

                                className="ta-history-toggle"

                                title="Chat history"

                                aria-label="Open chat history"

                                onClick={() =>

                                    setSidebarVisible(previous =>

                                        !previous
                                    )
                                }

                            >

                                <PanelLeft size={21} />

                            </button>


                            <button
    type="button"
    className="ta-desktop-history-toggle"
    title={desktopHistoryHidden ? "Show history" : "Hide history"}
    aria-label={desktopHistoryHidden ? "Show chat history" : "Hide chat history"}
    aria-expanded={!desktopHistoryHidden}
    onClick={() => setDesktopHistoryHidden(previous => !previous)}
>
    <PanelLeft size={19} />
</button>

<div className="ta-header-brand">

                                <Sparkles size={23} />

                            </div>


                            <div className="ta-header-title">

                                <h1>Tomato AI</h1>

                                <span>

                                    {activeTitle || "Personal assistant"}

                                </span>

                            </div>

                        </div>




                    </header>


                    <div

                        ref={feedRef}

                        className="ta-feed"

                        role="log"

                        aria-live="polite"

                    >

                        {hasMoreMessages && (

                            <button

                                type="button"

                                className="ta-older-messages"

                                disabled={loadingChat || busy}

                                onClick={loadOlderMessages}

                            >

                                Load older messages

                            </button>

                        )}


                        {loadingChat && messages.length === 0 ? (

                            <div className="ta-chat-loading">

                                <LoaderCircle

                                    size={30}

                                    className="ta-spin"

                                />

                                Loading conversation...

                            </div>

                        ) : messages.length === 0 && !busy ? (

                            <div className="ta-welcome">

                                <div className="ta-welcome-orb">

                                    <Sparkles size={43} />

                                </div>


                                <h2>

                                    Hello, {

                                        user.name?.split(" ")[0]

                                        || "there"

                                    }!

                                </h2>


                                <h3>

                                    How can I help you today?

                                </h3>

                            </div>

                        ) : null}


                        {messages.map((message, index) => (

                            <ChatMessage

                                key={message.id}

                                message={message}

                                busy={busy}

                                last={

                                    index === messages.length - 1

                                }

                                onExplainAgain={sendMessage}

                            />

                        ))}


                        {busy && (

                            <div className="ta-thinking">

                                <div className="ta-message-avatar">

                                    <Sparkles size={19} />

                                </div>


                                <div className="ta-thinking-dots">

                                    <span />

                                    <span />

                                    <span />

                                </div>

                                <small>Thinking...</small>

                            </div>

                        )}


                        {error && (

                            <div

                                className="ta-error"

                                role="alert"

                            >

                                <AlertCircle size={18} />

                                <span>{error}</span>

                            </div>

                        )}

                    </div>


                    <footer className="ta-composer">

                        <form

                            onSubmit={event => {

                                event.preventDefault();

                                sendMessage(question);
                            }}

                        >

                            <div className="ta-input">

                                <textarea

                                    ref={inputRef}

                                    value={question}

                                    rows={2}

                                    maxLength={2000}

                                    placeholder="Message Tomato AI..."

                                    onChange={event =>

                                        setQuestion(event.target.value)
                                    }

                                    onKeyDown={event => {

                                        if (

                                            event.key === "Enter"

                                            &&

                                            !event.shiftKey

                                            &&

                                            !event.nativeEvent.isComposing

                                        ) {

                                            event.preventDefault();

                                            sendMessage(question);
                                        }
                                    }}

                                />


                                <div className="ta-input-bottom">

                                    <span>

                                        {question.length}/2000

                                    </span>


                                    <button

                                        type="submit"

                                        className="ta-send"

                                        aria-label="Send message"

                                        disabled={

                                            busy

                                            ||

                                            loadingChat

                                            ||

                                            !question.trim()

                                        }

                                    >

                                        {busy

                                            ? (

                                                <LoaderCircle

                                                    size={22}

                                                    className="ta-spin"

                                                />

                                            )

                                            : <ArrowUp size={24} />

                                        }

                                    </button>

                                </div>

                            </div>

                        </form>


                        <p className="ta-disclaimer">

                            AI can make mistakes. Verify important information.

                        </p>

                    </footer>

                </section>

            </div>


            <DeleteChatModal

                conversation={deleteTarget}

                loading={deleting}

                onConfirm={deleteConversation}

                onCancel={() => setDeleteTarget(null)}

            />

        </main>

    );
}


export default function SupportPage() {

    const { user } = useAuth();


    if (!user) {

        return null;
    }


    return (

        <AssistantWorkspace

            key={user.id}

            user={user}

        />

    );
}