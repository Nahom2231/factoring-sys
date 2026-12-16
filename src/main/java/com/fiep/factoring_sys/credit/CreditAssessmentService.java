package com.fiep.factoring_sys.credit;

import com.fiep.factoring_sys.audit.AuditLogService;
import com.fiep.factoring_sys.exception.ResourceNotFoundException;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.UUID;

@Service
public class CreditAssessmentService {

    private final CreditAssessmentRepository repository;

    @Autowired(required = false)
    private AuditLogService auditLogService;

    public CreditAssessmentService(CreditAssessmentRepository repository) {
        this.repository = repository;
    }

    public CreditAssessment createAssessment(CreditAssessment assessment) {
        CreditAssessment saved = repository.save(assessment);
        logAudit("CREATE CREDIT ASSESSMENT (" + assessment.getDecision() + ")");
        return saved;
    }

    public List<CreditAssessment> getAllAssessments() {
        return repository.findAll();
    }

    public CreditAssessment updateAssessment(UUID id, CreditAssessment updatedAssessment) {
        CreditAssessment assessment = repository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Assessment not found"));

        assessment.setScore(updatedAssessment.getScore());
        assessment.setRemarks(updatedAssessment.getRemarks());
        assessment.setDecision(updatedAssessment.getDecision());
        assessment.setCompany(updatedAssessment.getCompany());

        CreditAssessment saved = repository.save(assessment);
        logAudit("UPDATE CREDIT ASSESSMENT (" + assessment.getDecision() + ")");
        return saved;
    }

    @Transactional
    public void deleteAssessment(UUID id) {
        if (id != null) {
            repository.deleteByAssessmentId(id);
            logAudit("DELETE CREDIT ASSESSMENT");
        }
    }

    private void logAudit(String action) {
        if (auditLogService != null) {
            auditLogService.log(auditLogService.getCurrentUser(), action);
        }
    }
}
