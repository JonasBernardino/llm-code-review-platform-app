package br.com.llmcodereview.experiment.domain;
import jakarta.persistence.*;
import java.time.Instant;
@Entity
@Table(name="experiment_model_invocations")
public class ExperimentModelInvocation {
    @Id @GeneratedValue(strategy=GenerationType.IDENTITY) public Long id;
    public String runId;
    public String datasetItemId;
    public Integer task;
    public Integer contextType;
    public String modelName;
    public String protocolVersion;
    public Boolean verifierEnabled;
    public String callPhase;
    public Integer sequenceNumber;
    @Column(columnDefinition="TEXT") public String messagesJson;
    @Column(columnDefinition="TEXT") public String toolsJson;
    @Column(columnDefinition="TEXT") public String responseJson;
    @Column(columnDefinition="TEXT") public String errorMessage;
    public Long inputTokensActual;
    public Long outputTokensActual;
    public Long totalTokensActual;
    public Long latencyMillis;
    public Instant startedAt;
    public Instant finishedAt;
    public ExperimentModelInvocation() {}
}
