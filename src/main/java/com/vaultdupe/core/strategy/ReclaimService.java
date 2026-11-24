package com.vaultdupe.core.strategy;

import com.vaultdupe.core.model.FileRecord;
import com.vaultdupe.core.model.ReclaimAction;
import com.vaultdupe.db.AuditLogDao;
import java.io.IOException;

/** Audits an operation before touching a file and stores its completion or failure. */
public final class ReclaimService {
    private final AuditLogDao audit;
    private final ReclaimStrategy trash = new TrashBinStrategy();
    private final ReclaimStrategy hardLink = new HardLinkStrategy();

    public ReclaimService(AuditLogDao audit) { this.audit = audit; }

    public ReclaimResult reclaim(long sessionId, FileRecord target, FileRecord keeper, ReclaimAction action) throws IOException {
        audit.validateSelection(sessionId, target, keeper, action);
        long auditId = audit.begin(sessionId, target, action == ReclaimAction.TRASH ? null : keeper, action);
        ReclaimResult result;
        try {
            result = switch (action) {
                case TRASH -> trash.reclaim(target, null);
                case HARDLINK -> hardLink.reclaim(target, keeper);
            };
        } catch (IOException | RuntimeException ex) {
            try { audit.fail(auditId, ex.getMessage()); }
            catch (IOException auditFailure) { ex.addSuppressed(auditFailure); }
            if (ex instanceof IOException io) throw io;
            throw new IOException("Could not complete " + action + " action", ex);
        }
        try { audit.complete(auditId); }
        catch (IOException ex) {
            throw new IOException("The file action succeeded, but its audit status could not be saved. Verify the file before retrying.", ex);
        }
        return result;
    }
}
