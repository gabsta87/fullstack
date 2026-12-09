export type BodyType = 'SLIM' | 'ATHLETIC' | 'AVERAGE' | 'CURVY' | 'ROUND';
export type EyeColor = 'BROWN' | 'HAZEL' | 'GREEN' | 'BLUE' | 'GREY';
export type HairColor = 'BLACK' | 'BROWN' | 'FAIR' | 'GINGER' | 'BLOND' | 'GREY' | 'COLORED';

export const BODY_TYPES_LIST: BodyType[] = ['SLIM', 'ATHLETIC', 'AVERAGE', 'CURVY', 'ROUND'];
export const EYES_COLOR_LIST: EyeColor[] = ['BROWN', 'HAZEL', 'GREEN', 'BLUE', 'GREY'];
export const HAIR_COLOR_LIST: HairColor[] = ['BLACK', 'BROWN', 'FAIR', 'GINGER', 'BLOND', 'GREY', 'COLORED'];

export interface PhotoItem {
  id: string;
  originalUrl: string;
  mainThumbUrl: string;
  sortOrder : number;
  type?: 'image';
  /** Bytes on disk (original and thumbnail); 0 for older photos */
  fileSize?: number | null;
}

export interface VideoItem {
  id: string;
  url: string;
  /** JPEG frame of the video, once processed */
  thumbnailUrl?: string | null;
  /** Seconds */
  duration?: number | null;
  /** Bytes on disk once processed */
  fileSize?: number | null;
  sortOrder : number;
  /** Visitors only receive READY videos; the owner also sees the others */
  status?: 'PROCESSING' | 'READY' | 'FAILED';
  /** VIDEO_UNREADABLE, VIDEO_TOO_LONG or VIDEO_PROCESSING_FAILED */
  failureReason?: string | null;
  type?: 'video';
}

export interface Comment {
  id: number;
  content: string;
  authorId: string;
  workerId: string;
  authorUsername: string;
  date: string;
  /** Commented profile (shown in the client's "My comments") */
  workerUsername?: string;
  workerThumbUrl?: string;
  /** Flagged by the advertiser: hidden from the public until an admin decides (seen by its author, the advertiser, admins) */
  flagged?: boolean;
  /** An admin kept it after a flag: it cannot be flagged again until its author edits it. */
  kept?: boolean;
  /** An admin upheld the flag: hidden for good, its author can neither edit nor delete it. */
  rejected?: boolean;
}

/** Matches FlaggedCommentDTO: a comment waiting for an admin (Reports tab). */
export interface FlaggedComment {
  id: number;
  content: string;
  date: string;
  flaggedAt: string;
  flagReason: string | null;
  authorId: string;
  authorUsername: string;
  authorEmail: string;
  workerId: string;
  workerUsername: string;
  /** Comments this advertiser flagged so far, and how many an admin restored */
  workerCommentsFlagged: number;
  workerFlagsRejected: number;
}

export interface AdminWorkerReport{
  workerId: string;
  workerUsername: string;
  workerEmail: string;
  banned: boolean;
  locked: boolean;
  reportCount: number;
  reports: Report[];
}

/** One report in the "all reports" view (flattened from the per-profile summary). */
export interface ReportRow {
  reportId: number;
  workerId: string;
  workerUsername: string;
  workerEmail: string;
  authorEmail: string;
  reportStatus: string;
  reason: string;
  createdAt: string;
}

export interface Report{
  reportId: number;
  authorId: string | null;
  authorEmail: string;
  reportStatus : string;
  reason: string;
  createdAt: string;
}
