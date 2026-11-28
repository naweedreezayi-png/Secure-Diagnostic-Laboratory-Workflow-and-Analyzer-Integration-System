package com.kabul.labworkflow.repository;

import com.kabul.labworkflow.domain.Result;
import com.kabul.labworkflow.domain.ResultVersion;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface ResultVersionRepository extends JpaRepository<ResultVersion, Long> {
    List<ResultVersion> findByResultOrderByVersionNumberAsc(Result result);
}
