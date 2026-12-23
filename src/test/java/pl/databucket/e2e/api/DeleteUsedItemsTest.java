package pl.databucket.e2e.api;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import pl.databucket.e2e.support.ApiResponse;
import pl.databucket.e2e.support.ApiSuite;
import pl.databucket.e2e.support.Area;
import pl.databucket.e2e.support.TestProject;

import java.util.List;
import java.util.Map;

import static pl.databucket.e2e.support.Call.call;
import static pl.databucket.e2e.support.Json.obj;
import static pl.databucket.e2e.support.UserKey.ADMIN;
import static pl.databucket.e2e.support.Verify.verify;
import static pl.databucket.e2e.support.Verify.verifyAll;

/** Items of Settings that others use: they can't be deleted, or the others let them go. */
@ApiSuite
@Area(Area.SETTINGS)
@DisplayName("Deleting used items")
class DeleteUsedItemsTest {

    private static final Map<String, Object> NO_ACTIONS = obj("properties", List.of(), "actions", obj("type", "remove", "properties", List.of()));

    private static Number create(TestProject project, String path, Map<String, Object> body) {
        return project.quietly(ADMIN).post(path, call().body(body).expect(201)).path("id");
    }

    private static void refused(ApiResponse response, String user) {
        verifyAll(v -> v
                .that("status", response.status(), 403)
                .that("the message names what uses it", response.text().contains(user), true));
    }

    @Test
    @DisplayName("An enum used only by a class can not be deleted")
    void an_enum_of_a_class(TestProject project) {
        Number levels = create(project, "/api/enums", obj("name", "levels", "iconsEnabled", false, "items", List.of(obj("value", "gold", "text", "Gold"))));
        create(project, "/api/classes", obj("name", "member", "configuration", List.of(
                obj("uuid", "u-level", "title", "Level", "path", "$.level", "type", "select", "enumId", levels))));

        refused(project.as(ADMIN).delete("/api/enums/" + levels), "member");
    }

    @Test
    @DisplayName("An enum can be deleted next to columns without properties")
    void an_enum_next_to_columns_without_properties(TestProject project) {
        Number levels = create(project, "/api/enums", obj("name", "levels", "iconsEnabled", false, "items", List.of(obj("value", "gold", "text", "Gold"))));
        create(project, "/api/columns", obj("name", "cols", "configuration", obj("columns", List.of())));

        verify("status", project.as(ADMIN).delete("/api/enums/" + levels).status(), 204);
    }

    @Test
    @DisplayName("A class in whose buckets a task is available can not be deleted")
    void a_class_of_a_task(TestProject project) {
        Number member = create(project, "/api/classes", obj("name", "member", "configuration", List.of()));
        create(project, "/api/tasks", obj("name", "clean", "classesIds", List.of(member), "configuration", NO_ACTIONS));

        refused(project.as(ADMIN).delete("/api/classes/" + member), "clean");
    }

    @Test
    @DisplayName("A deleted bucket is no longer in its tasks")
    void a_bucket_of_a_task(TestProject project) {
        long orders = project.createBucket("orders");
        long users = project.createBucket("users");
        create(project, "/api/tasks", obj("name", "clean", "bucketsIds", List.of(orders, users), "configuration", NO_ACTIONS));

        project.as(ADMIN).delete("/api/buckets/" + orders, call().expect(204));

        List<Number> left = project.as(ADMIN).get("/api/tasks", call().expect(200)).<List<Map<String, List<Number>>>>path("").get(0).get("bucketsIds");
        verify("buckets of the task", left.stream().map(Number::longValue).toList(), List.of(users));
    }

    @Test
    @DisplayName("A tag used by a filter, a task or a job can not be deleted; one only set on rows can")
    void a_tag_in_use(TestProject project) {
        long orders = project.createBucket("orders");
        Number filtered = create(project, "/api/tags", obj("name", "filtered", "bucketsIds", List.of(orders)));
        Number set = create(project, "/api/tags", obj("name", "set", "bucketsIds", List.of(orders)));
        Number inJob = create(project, "/api/tags", obj("name", "in job", "bucketsIds", List.of(orders)));
        Number onRow = create(project, "/api/tags", obj("name", "on row", "bucketsIds", List.of(orders)));
        create(project, "/api/filters", obj("name", "by tag", "configuration", obj("properties", List.of(),
                "logic", obj("and", List.of(obj("==", List.of(obj("var", "tagId"), filtered)))))));
        Number task = create(project, "/api/tasks", obj("name", "mark", "bucketsIds", List.of(orders), "configuration",
                obj("properties", List.of(), "actions", obj("type", "modify", "setTag", true, "tagId", set, "properties", List.of()))));
        create(project, "/api/task-schedules", obj("name", "nightly", "taskId", task, "bucketId", orders, "timeZone", "UTC",
                "enabled", false, "rules", List.of(List.of("tagId", "in", List.of(inJob)))));
        project.quietly(ADMIN).post("/api/bucket/orders", call().body(obj("tagId", onRow, "properties", obj("number", 1))).expect(201));

        refused(project.as(ADMIN).delete("/api/tags/" + filtered), "by tag");
        refused(project.as(ADMIN).delete("/api/tags/" + set), "mark");
        refused(project.as(ADMIN).delete("/api/tags/" + inJob), "nightly");
        verify("a tag only on a row: status", project.as(ADMIN).delete("/api/tags/" + onRow).status(), 204);
    }
}
