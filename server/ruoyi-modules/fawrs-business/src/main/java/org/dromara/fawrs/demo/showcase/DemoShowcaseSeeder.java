package org.dromara.fawrs.demo.showcase;

import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

@Component
@RequiredArgsConstructor
public class DemoShowcaseSeeder {

    private final DemoShowcaseCleaner cleaner;
    private final DemoShowcaseOrganization organization;
    private final DemoShowcaseCatalog catalog;
    private final DemoShowcaseSales sales;
    private final DemoShowcaseCommission commission;
    private final DemoShowcaseFulfillment fulfillment;
    private final DemoShowcaseNotifications notifications;

    @Transactional(rollbackFor = Exception.class)
    public void seed() {
        cleaner.clear();
        DemoShowcaseOrganization.OrgContext org = organization.ensure();
        DemoShowcaseCatalog.CatalogContext catalogContext = catalog.seed();
        DemoShowcaseSales.SalesContext salesContext = sales.seed(org, catalogContext);
        commission.seed(org, salesContext);
        fulfillment.seed(org, salesContext);
        notifications.seed(org);
    }
}
