package com.kabul.labworkflow.repository;

import com.kabul.labworkflow.domain.QcRule;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface QcRuleRepository extends JpaRepository<QcRule, Long> {
    List<QcRule> findByTestCodeAndActiveTrue(String testCode);
}
