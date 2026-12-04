import { AdminLog } from '../models/common.model';
import { auditLogChoices, EMPTY_AUDIT_LOG_FILTER, filterAuditLogs } from './audit-log-filter';

const log = (over: Partial<AdminLog>): AdminLog => ({
  id: 1, adminId: 'a1', adminName: 'Alice', actionType: 'BAN', createdAt: '2026-11-26T10:00:00', ...over,
});

describe('audit log filter', () => {
  const logs = [
    log({ id: 1, adminId: 'a1', adminName: 'Alice', actionType: 'UPDATE_WORKER_STATUS', targetLabel: 'Luna', targetId: 'w-1', targetEmail: 'luna@venus.test' }),
    log({ id: 2, adminId: 'a2', adminName: 'Bob', actionType: 'COMMENT_DELETED', targetSnapshot: '{"workerEmail":"luna@venus.test"}' }),
    log({ id: 3, adminId: 'a2', adminName: 'Bob', actionType: 'CREATE_SERVICE', targetLabel: 'Massage' }),
  ];

  it('keeps everything without a filter', () => {
    expect(filterAuditLogs(logs, EMPTY_AUDIT_LOG_FILTER).length).toBe(3);
  });

  it('filters by admin and by action', () => {
    expect(filterAuditLogs(logs, { ...EMPTY_AUDIT_LOG_FILTER, adminId: 'a2' }).map(l => l.id)).toEqual([2, 3]);
    expect(filterAuditLogs(logs, { ...EMPTY_AUDIT_LOG_FILTER, actionType: 'CREATE_SERVICE' }).map(l => l.id)).toEqual([3]);
  });

  it('finds every action on one target by email, including deleted items (snapshot); never by id', () => {
    expect(filterAuditLogs(logs, { ...EMPTY_AUDIT_LOG_FILTER, text: 'LUNA@venus' }).map(l => l.id)).toEqual([1, 2]);
    expect(filterAuditLogs(logs, { ...EMPTY_AUDIT_LOG_FILTER, text: 'w-1' }).map(l => l.id)).toEqual([]);
    expect(filterAuditLogs(logs, { ...EMPTY_AUDIT_LOG_FILTER, text: 'massage' }).map(l => l.id)).toEqual([3]);
  });

  it('keeps the entries of a range of days', () => {
    const dated = [log({ id: 1, createdAt: '2026-11-20T09:00:00' }), log({ id: 2, createdAt: '2026-11-26T23:30:00' })];
    expect(filterAuditLogs(dated, { ...EMPTY_AUDIT_LOG_FILTER, from: '2026-11-21' }).map(l => l.id)).toEqual([2]);
    expect(filterAuditLogs(dated, { ...EMPTY_AUDIT_LOG_FILTER, to: '2026-11-20' }).map(l => l.id)).toEqual([1]);
    expect(filterAuditLogs(dated, { ...EMPTY_AUDIT_LOG_FILTER, from: '2026-11-26', to: '2026-11-26' }).map(l => l.id)).toEqual([2]);
  });

  it('lists each admin and action once', () => {
    const choices = auditLogChoices(logs);
    expect(choices.admins).toEqual([{ id: 'a1', name: 'Alice' }, { id: 'a2', name: 'Bob' }]);
    expect(choices.actions).toEqual(['COMMENT_DELETED', 'CREATE_SERVICE', 'UPDATE_WORKER_STATUS']);
  });
});
