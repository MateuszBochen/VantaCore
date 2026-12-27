package vantaCore.application.shared.domain.bus;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * Keeps TransactionMiddleware from wrapping this command/query in one transaction - for messages
 * that orchestrate other commands which must each commit or fail on their own (bulk update: one
 * failing ticket mustn't undo the others), or that run long external calls a transaction shouldn't
 * stay open for. The commands they dispatch still get their own transactions.
 */
@Retention(RetentionPolicy.RUNTIME)
@Target(ElementType.TYPE)
public @interface NotTransactional {
    String reason();
}
