package com.driedfish.project_psychology_health_assist.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.driedfish.project_psychology_health_assist.common.DTO.response.RiskCountDTO;
import com.driedfish.project_psychology_health_assist.common.entity.ConsultationSession;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Select;

import java.util.List;

@Mapper
public interface ConsultationSessionMapper extends BaseMapper<ConsultationSession> {

    // 按风险等级聚合，交给数据库算：只回「等级 → 数量」几行，不把 JSON 拉进内存
    // JSON_VALID 挡住脏数据，否则 TEXT 列上的 JSON_EXTRACT 会直接报 3141
    @Select("SELECT CASE WHEN JSON_VALID(last_emotion_analysis) " +
            "THEN JSON_UNQUOTE(JSON_EXTRACT(last_emotion_analysis, '$.riskLevel')) ELSE NULL END AS riskLevel, " +
            "COUNT(*) AS cnt " +
            "FROM consultation_session WHERE last_emotion_analysis IS NOT NULL " +
            "GROUP BY riskLevel")
    List<RiskCountDTO> countByRiskLevel();
}
