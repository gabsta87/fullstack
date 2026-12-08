import {UserRole} from './roles';

/**
 * OPEN: waiting for an admin (the user wrote last) · ANSWERED: an admin replied ·
 * CLOSED: handled by an admin without a reply. Writing again reopens a ticket.
 */
export type TicketStatus = 'OPEN' | 'ANSWERED' | 'CLOSED';

/** Admin inbox filter. */
export type TicketFilter = 'PENDING' | 'HANDLED' | 'ALL';

// ── User side ────────────────────────────────────────────────────────────────

export interface SupportMessage {
  id: number;
  /** True for a reply of the support team (signed with the pseudonym of the admin who wrote it, never their address). */
  fromSupport: boolean;
  /** Pseudonym of the admin who wrote a reply; null for one's own messages or once that admin is deleted. */
  supportName?: string | null;
  content: string;
  createdAt: string;
}

export interface SupportTicket {
  id: number;
  subject: string;
  status: TicketStatus;
  createdAt: string;
  lastMessageAt: string;
  /** An admin replied and the user has not opened the ticket since. */
  unread: boolean;
  /** Only filled when one ticket is opened. */
  messages: SupportMessage[] | null;
}

// ── Admin side ───────────────────────────────────────────────────────────────

export interface AdminRef {
  id: string;
  name: string;
}

export interface AdminSupportTicket {
  id: number;
  subject: string;
  status: TicketStatus;
  createdAt: string;
  lastMessageAt: string;
  messageCount: number;
  user: { id: string; username: string | null; email: string | null; role: UserRole; banned: boolean; locked: boolean };
  /** Last admin who replied or closed it (null if none, or deleted). */
  handledBy: AdminRef | null;
  handledAt: string | null;
  /** All the tickets of this user, this one included. */
  userTicketCount: number;
}

export interface AdminSupportMessage {
  id: number;
  fromAdmin: boolean;
  /** The admin who wrote a reply (null for the user's messages, or once that admin was deleted). */
  admin: AdminRef | null;
  content: string;
  createdAt: string;
}

export interface AdminSupportTicketDetail {
  ticket: AdminSupportTicket;
  messages: AdminSupportMessage[];
  otherTickets: AdminSupportTicket[];
}

/** What the admins still have to handle (dashboard badges). */
export interface PendingCounts {
  messages: number;
  certifications: number;
  reports: number;
  /** Advertisers whose birthdate gives an age under 18 (hidden profiles, not banned yet). */
  minors: number;
  /** Comments flagged by advertisers (Reports tab). */
  comments: number;
  /** Age verifications waiting for an admin (Certifications tab, with the photo ones). */
  ageCertifications: number;
  total: number;
}

export const NO_PENDING: PendingCounts = {messages: 0, certifications: 0, reports: 0, minors: 0, comments: 0, ageCertifications: 0, total: 0};
