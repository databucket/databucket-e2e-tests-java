package pl.databucket.e2e.client;

import com.fasterxml.jackson.databind.JsonNode;
import pl.databucket.e2e.model.DatasetImport;
import pl.databucket.e2e.model.DatasetInfo;
import pl.databucket.e2e.model.ManagedProject;
import pl.databucket.e2e.model.ManagedUser;
import pl.databucket.e2e.support.Api;
import pl.databucket.e2e.support.ApiResponse;
import pl.databucket.e2e.support.Json;

import java.util.List;
import java.util.Map;

import static pl.databucket.e2e.support.Call.call;

/** The management of all projects and users (SUPER). */
public final class Management {

    private final Api api;

    public Management(Api api) {
        this.api = api;
    }

    public Resource<ManagedProject> projects() {
        return new Resource<>(api, "/api/manage/projects", ManagedProject.class);
    }

    public Resource<ManagedUser> users() {
        return new Resource<>(api, "/api/manage/users", ManagedUser.class);
    }

    /** The number of objects of each kind in the project ("Buckets", "Data rows"...). */
    public Map<String, Integer> content(int projectId) {
        return api.get("/api/manage/projects/" + projectId + "/content", call().expect(200))
                .as(Json.MAPPER.getTypeFactory().constructMapType(Map.class, String.class, Integer.class));
    }

    public ApiResponse tryContent(int projectId) {
        return api.get("/api/manage/projects/" + projectId + "/content");
    }

    /** Removes everything in the project except the project and its users. */
    public void clear(int projectId) {
        api.post("/api/manage/projects/" + projectId + "/clear", call().expect(204));
    }

    public List<DatasetInfo> datasets() {
        return api.get("/api/manage/projects/datasets", call().expect(200)).asListOf(DatasetInfo.class);
    }

    /** The project as a dataset (JSON), to import into another, empty project. */
    public JsonNode export(int projectId) {
        return Json.parseOrNull(api.get("/api/manage/projects/" + projectId + "/dataset", call().expect(200)).text());
    }

    /** Imports a dataset file into an empty project; the answer has the number of rows. */
    public ApiResponse importDataset(int projectId, Object dataset) {
        return api.post("/api/manage/projects/" + projectId + "/dataset", call().body(dataset));
    }

    /** Starts the import of a dataset file in the background (3.29.2): 202 with the import, see {@link #waitForImport}. */
    public ApiResponse importDatasetInBackground(int projectId, Object dataset) {
        return api.post("/api/manage/projects/" + projectId + "/dataset?background=true", call().body(dataset));
    }

    /** Imports a built-in dataset (e.g. "demo"), in the background or answering when it's done. */
    public ApiResponse importBuiltIn(int projectId, String datasetId, boolean background) {
        return api.post("/api/manage/projects/" + projectId + "/datasets/" + datasetId
                + (background ? "?background=true" : ""), call());
    }

    public ApiResponse datasetImport(int projectId, long importId) {
        return api.get("/api/manage/projects/" + projectId + "/dataset-imports/" + importId);
    }

    /** Asks for the state of the import every second until it isn't RUNNING (at most two minutes). */
    public DatasetImport waitForImport(int projectId, long importId) {
        long until = System.currentTimeMillis() + 120_000;
        while (true) {
            DatasetImport state = api.get("/api/manage/projects/" + projectId + "/dataset-imports/" + importId,
                    call().expect(200)).as(DatasetImport.class);
            if (!"RUNNING".equals(state.state()) || System.currentTimeMillis() > until)
                return state;
            try {
                Thread.sleep(1000);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                return state;
            }
        }
    }

    /** Creates the user, or brings back the deleted user of that name with these values (3.29.3). */
    public ApiResponse createOrRestoreUser(Object user) {
        return api.post("/api/manage/users?restore=true", call().body(user));
    }

    public ApiResponse resetPassword(String username, String password) {
        return api.post("/api/manage/users/password/reset", call().body(Map.of("username", username, "password", password)));
    }

    /** changePassword = false: the user doesn't have to change the password at the next sign-in. */
    public ApiResponse resetPassword(String username, String password, boolean changePassword) {
        return api.post("/api/manage/users/password/reset",
                call().body(Map.of("username", username, "password", password, "changePassword", changePassword)));
    }
}
