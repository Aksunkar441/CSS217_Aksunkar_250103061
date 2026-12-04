import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;

// User roles

enum UserRole {
    VIEWER,
    EDITOR,
    ADMIN
}

// Access violation raised by the protection proxy
class AccessViolationException extends RuntimeException {
    public AccessViolationException(String message) {
        super(message);
    }
}

// Target interface
interface DocumentRepository {
    String readDoc(String docId);
    void deleteDoc(String docId);
}

// Real Subject
class ConfidentialVault implements DocumentRepository {
    private final Map<String, String> documents = new LinkedHashMap<>();
    private int deleteCount;

    public ConfidentialVault() {
        documents.put("DOC-101", "Confidential quarterly financial report");
        documents.put("DOC-102", "Corporate security policy");
        documents.put("DOC-103", "Product strategy and roadmap");
    }

    @Override
    public String readDoc(String docId) {
        String document = documents.get(docId);

        if (document == null) {
            throw new IllegalArgumentException("Document not found: " + docId);
        }

        System.out.println("[VAULT] Reading document: " + docId);
        return document;
    }

    @Override
    public void deleteDoc(String docId) {
        if (!documents.containsKey(docId)) {
            throw new IllegalArgumentException("Document not found: " + docId);
        }

        documents.remove(docId);
        deleteCount++;
        System.out.println("[VAULT] Deleted document: " + docId);
    }

    public boolean containsDocument(String docId) {
        return documents.containsKey(docId);
    }

    public int getDeleteCount() {
        return deleteCount;
    }

    public Map<String, String> getDocumentsSnapshot() {
        return Collections.unmodifiableMap(new LinkedHashMap<>(documents));
    }
}

// Protection Proxy
class RoleAccessProxy implements DocumentRepository {
    private final DocumentRepository repository;
    private final UserRole currentUserRole;

    public RoleAccessProxy(DocumentRepository repository, UserRole currentUserRole) {
        this.repository = Objects.requireNonNull(repository, "Repository cannot be null");
        this.currentUserRole = Objects.requireNonNull(currentUserRole, "User role cannot be null");
    }

    @Override
    public String readDoc(String docId) {
        // All three roles are allowed to read documents.
        System.out.println("[PROXY] Read access granted for role: " + currentUserRole);
        return repository.readDoc(docId);
    }

    @Override
    public void deleteDoc(String docId) {
        // Viewer is read-only. Editor and Admin may delete documents.
        if (currentUserRole == UserRole.VIEWER) {
            throw new AccessViolationException(
                "Role " + currentUserRole + " is not allowed to delete documents"
            );
        }

        System.out.println("[PROXY] Delete access granted for role: " + currentUserRole);
        repository.deleteDoc(docId);
    }
}

// Client and verification
public class RoleAccessProxyCorporateDocumentVault {

    private static void expectAccessViolation(Runnable action) {
        try {
            action.run();
        } catch (AccessViolationException e) {
            System.out.println("[ACCESS DENIED] " + e.getMessage());
            return;
        }

        throw new IllegalStateException("Expected access violation was not thrown");
    }

    public static void main(String[] args) {
        ConfidentialVault vault = new ConfidentialVault();

        System.out.println("=== Protection Proxy: Corporate Document Vault ===");

        // Viewer can read, but cannot delete.
        System.out.println("\n--- Viewer ---");
        DocumentRepository viewerProxy = new RoleAccessProxy(vault, UserRole.VIEWER);
        String document = viewerProxy.readDoc("DOC-101");
        System.out.println("[CLIENT] Document content: " + document);

        int deleteCountBeforeDeniedAttempt = vault.getDeleteCount();
        expectAccessViolation(() -> viewerProxy.deleteDoc("DOC-101"));

        if (vault.getDeleteCount() != deleteCountBeforeDeniedAttempt
                || !vault.containsDocument("DOC-101")) {
            throw new IllegalStateException("Unauthorized deletion reached the vault");
        }

        // Editor can read and delete.
        System.out.println("\n--- Editor ---");
        DocumentRepository editorProxy = new RoleAccessProxy(vault, UserRole.EDITOR);
        editorProxy.deleteDoc("DOC-102");

        if (vault.containsDocument("DOC-102")) {
            throw new IllegalStateException("Editor deletion was not applied");
        }

        // Admin can also delete.
        System.out.println("\n--- Admin ---");
        DocumentRepository adminProxy = new RoleAccessProxy(vault, UserRole.ADMIN);
        adminProxy.deleteDoc("DOC-103");

        if (vault.containsDocument("DOC-103")) {
            throw new IllegalStateException("Admin deletion was not applied");
        }

        // Verify the remaining state and total successful deletions.
        if (!vault.containsDocument("DOC-101") || vault.getDeleteCount() != 2) {
            throw new IllegalStateException("Vault state verification failed");
        }

        System.out.println("\n=== Verification Results ===");
        System.out.println("Viewer read access: verified");
        System.out.println("Viewer deletion blocked before reaching vault: verified");
        System.out.println("Editor deletion access: verified");
        System.out.println("Admin deletion access: verified");
        System.out.println("Successful deletions: " + vault.getDeleteCount());
        System.out.println("Remaining documents: " + vault.getDocumentsSnapshot().keySet());
        System.out.println("\nAll protection proxy checks passed!");
    }
}
