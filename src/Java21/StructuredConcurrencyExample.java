package Java21;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.util.concurrent.StructuredTaskScope;
import java.util.concurrent.StructuredTaskScope.Subtask;

/**
 * Structured Concurrency Example - Fetching User Profile Data
 *
 * Scenario: Build a complete user profile by fetching data from multiple endpoints concurrently
 * - User info
 * - User's posts
 * - User's todos
 *
 * Using JSONPlaceholder API (https://jsonplaceholder.typicode.com/)
 */
public class StructuredConcurrencyExample {

    public static void main(String[] args) {
        System.out.println("=== Structured Concurrency Example ===\n");

        long startTime = System.currentTimeMillis();

        try {
            UserProfile profile = fetchUserProfile(1);

            long endTime = System.currentTimeMillis();

            System.out.println("\n" + profile);
            System.out.println("\nTotal time: " + (endTime - startTime) + "ms");
            System.out.println("\nNote: All 3 API calls ran CONCURRENTLY using virtual threads!");

        } catch (Exception e) {
            System.err.println("Error fetching user profile: " + e.getMessage());
            e.printStackTrace();
        }
    }

    /**
     * Fetches complete user profile by calling 3 APIs concurrently
     * This is the STRUCTURED CONCURRENCY magic!
     */
    static UserProfile fetchUserProfile(int userId) throws Exception {
        try (var scope = new StructuredTaskScope.ShutdownOnFailure()) {

            System.out.println("Starting 3 concurrent API calls...\n");

            // Fork 3 tasks - they run concurrently on virtual threads
            Subtask<String> userTask = scope.fork(() -> fetchUser(userId));
            Subtask<String> postsTask = scope.fork(() -> fetchUserPosts(userId));
            Subtask<String> todosTask = scope.fork(() -> fetchUserTodos(userId));

            // Wait for all tasks to complete (or any to fail)
            scope.join();           // Wait for all to finish
            scope.throwIfFailed();  // Throw if any failed

            // All tasks succeeded - get results
            return new UserProfile(
                userTask.get(),
                postsTask.get(),
                todosTask.get()
            );
        }
    }

    static String fetchUser(int userId) throws Exception {
        System.out.println("[User] Starting request...");
        String json = callApi("https://jsonplaceholder.typicode.com/users/" + userId);
        System.out.println("[User] ✓ Completed");
        return json;
    }

    static String fetchUserPosts(int userId) throws Exception {
        System.out.println("[Posts] Starting request...");
        String json = callApi("https://jsonplaceholder.typicode.com/posts?userId=" + userId);
        System.out.println("[Posts] ✓ Completed");
        return json;
    }

    static String fetchUserTodos(int userId) throws Exception {
        System.out.println("[Todos] Starting request...");
        String json = callApi("https://jsonplaceholder.typicode.com/todos?userId=" + userId);
        System.out.println("[Todos] ✓ Completed");
        return json;
    }

    static String callApi(String url) throws Exception {
        HttpClient client = HttpClient.newHttpClient();
        HttpRequest request = HttpRequest.newBuilder()
            .uri(URI.create(url))
            .GET()
            .build();

        HttpResponse<String> response = client.send(request, HttpResponse.BodyHandlers.ofString());

        if (response.statusCode() != 200) {
            throw new RuntimeException("API call failed: " + response.statusCode());
        }

        return response.body();
    }

    record UserProfile(String user, String posts, String todos) {
        @Override
        public String toString() {
            return "User Profile:\n" +
                   "- User data: " + truncate(user, 100) + "\n" +
                   "- Posts: " + countItems(posts) + " posts\n" +
                   "- Todos: " + countItems(todos) + " todos";
        }

        private String truncate(String s, int maxLen) {
            return s.length() > maxLen ? s.substring(0, maxLen) + "..." : s;
        }

        private int countItems(String jsonArray) {
            // Simple count of objects in JSON array
            return jsonArray.split("\\{").length - 1;
        }
    }
}
