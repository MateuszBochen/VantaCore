package vantaCore.connector.azureDevOps.mapping;

/** The ticket has a type or a status that the project didn't have when the mapping was checked. */
public class UnmappedTicketException extends RuntimeException {

    private UnmappedTicketException(String message) {
        super(message);
    }

    public static UnmappedTicketException ofType(Ticket ticket) {
        return new UnmappedTicketException("the issue type " + ticket.issueTypeId() + " is not in the mapping");
    }

    public static UnmappedTicketException ofStatus(Ticket ticket) {
        return new UnmappedTicketException("the status " + ticket.statusId() + " has no state in the mapping");
    }
}
