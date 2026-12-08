import { notFound } from "next/navigation";
import { caseReviewHref } from "../../case-review-routes";
import { isDemo } from "../../employee-service";
import { supportSections, type SupportSection } from "../../support-routes";
import { Faq } from "../faq";
import { Guidelines } from "../guidelines";
import { LawReference } from "../law-reference";
import { HelpContacts, Permissions, RelatedSites, Retention } from "../reference-pages";

export default async function SupportSectionPage({ params, searchParams }: PageProps<"/support/[section]">) {
  const [{ section }, { from, view, incident, returnTo }] = await Promise.all([params, searchParams]);
  if (!Object.hasOwn(supportSections, section)) notFound();

  const fromLogin = from === "login";
  switch (section as SupportSection) {
    case "guidelines": return <Guidelines />;
    case "law": return <LawReference />;
    case "permissions": {
      const caseId = typeof incident === "string" && /^\d+$/.test(incident) ? incident : undefined;
      const historyHref = isDemo ? caseReviewHref(caseId ?? "125", "history") : "/incidents/mine";
      return <Permissions historyHref={historyHref} />;
    }
    case "sites": return <RelatedSites />;
    case "faq": {
      if (view === "contacts") return <HelpContacts fromLogin={fromLogin} />;
      const previous = typeof returnTo === "string" &&
        /^\/(?:incidents(?:\/[a-z0-9-]+)*|support\/(?:guidelines|law|permissions|sites|retention))$/.test(returnTo)
        ? returnTo : "/";
      return <Faq backHref={fromLogin ? "/login" : previous} />;
    }
    case "retention": return <Retention />;
  }
}
