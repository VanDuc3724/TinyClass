package com.tinyclass.auth;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.scheduling.concurrent.ThreadPoolTaskScheduler;

@Configuration(proxyBeanMethods = false)
@ConditionalOnProperty(name = "tinyclass.mail.enabled", havingValue = "true")
class AccountMailDelivery {
    private static final Logger log = LoggerFactory.getLogger(AccountMailDelivery.class);
    private static final int BATCH_SIZE = 10;
    private final AccountMailQueue queue;
    private final AccountMailer mailer;

    AccountMailDelivery(AccountMailQueue queue, AccountMailer mailer) {
        this.queue = queue;
        this.mailer = mailer;
    }

    @Bean(defaultCandidate = false)
    ThreadPoolTaskScheduler accountMailScheduler() {
        var scheduler = new ThreadPoolTaskScheduler();
        scheduler.setThreadNamePrefix("account-mail-");
        return scheduler;
    }

    @Scheduled(fixedDelay = 1000, scheduler = "accountMailScheduler")
    void deliver() {
        queue.prune();
        for (int count = 0; count < BATCH_SIZE; count++) {
            var claim = queue.claim();
            if (claim.isEmpty()) return;
            deliver(claim.get());
        }
    }

    private void deliver(AccountMailQueue.Claim claim) {
        try {
            var message = queue.message(claim);
            if (!claim.notification() || queue.notificationStillEligible(claim, message.recipient())) {
                mailer.deliver(message);
            }
        } catch (RuntimeException exception) {
            // SMTP and deserialization diagnostics can include the address and raw token.
            if (claim.attempts() == AccountMailQueue.MAX_ATTEMPTS) {
                queue.remove(claim);
                log.warn("Account email could not be delivered after {} attempts", claim.attempts());
            } else {
                queue.retry(claim);
            }
            return;
        }
        queue.remove(claim);
    }
}
