package pl.databucket.e2e.model;

/**
 * An import of a dataset started with ?background=true (3.29.2): state RUNNING, DONE (rows) or FAILED (message).
 */
public record DatasetImport(long id, int projectId, String dataset, String state, Integer rows, String message,
                            String startedBy, String startedAt, String finishedAt) {
}
