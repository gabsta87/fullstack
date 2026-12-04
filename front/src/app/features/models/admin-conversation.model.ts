/** One message of a private conversation between two admins. */
export interface AdminConversationMessage {
  id: number;
  /** Written by the admin reading it. */
  mine: boolean;
  authorName: string;
  content: string;
  createdAt: string;
}

/** A private conversation between two admins, as one of them sees it. */
export interface AdminConversation {
  id: number;
  subject: string;
  /** The other admin; null once their account is deleted (the conversation is read-only then). */
  otherId: string | null;
  /** Their pseudonym (their address while they have none yet). */
  otherName: string;
  /** Their address, shown smaller; null once their account is deleted. */
  otherEmail: string | null;
  otherDeleted: boolean;
  unread: boolean;
  createdAt: string;
  lastMessageAt: string;
  /** Only filled when one conversation is opened. */
  messages: AdminConversationMessage[] | null;
}
