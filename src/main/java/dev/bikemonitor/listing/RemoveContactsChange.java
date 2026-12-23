package dev.bikemonitor.listing;

import liquibase.change.custom.CustomTaskChange;
import liquibase.database.Database;
import liquibase.database.jvm.JdbcConnection;
import liquibase.exception.CustomChangeException;
import liquibase.exception.ValidationErrors;
import liquibase.resource.ResourceAccessor;

import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.Statement;

/** Cleans the ads stored before contacts were removed. Liquibase runs it once (change set 012-remove-contacts). */
public class RemoveContactsChange implements CustomTaskChange {

    private int cleaned;

    @Override
    public void execute(Database database) throws CustomChangeException {
        JdbcConnection connection = (JdbcConnection) database.getConnection();
        try (Statement select = connection.createStatement();
             PreparedStatement update = connection.prepareStatement("UPDATE listing SET title = ?, description = ? WHERE id = ?");
             ResultSet rs = select.executeQuery("SELECT id, title, description FROM listing")) {
            while (rs.next()) {
                String title = rs.getString("title");
                String description = rs.getString("description");
                String newTitle = Contacts.remove(title);
                String newDescription = Contacts.remove(description);
                if (newTitle.equals(title) && (description == null || newDescription.equals(description))) {
                    continue;
                }
                update.setString(1, newTitle);
                update.setString(2, newDescription);
                update.setLong(3, rs.getLong("id"));
                update.executeUpdate();
                cleaned++;
            }
        } catch (Exception e) {
            throw new CustomChangeException("Removing contacts failed", e);
        }
    }

    @Override
    public String getConfirmationMessage() {
        return "Phone numbers and emails removed from " + cleaned + " ad(s)";
    }

    @Override
    public void setUp() {
    }

    @Override
    public void setFileOpener(ResourceAccessor resourceAccessor) {
    }

    @Override
    public ValidationErrors validate(Database database) {
        return new ValidationErrors();
    }
}
