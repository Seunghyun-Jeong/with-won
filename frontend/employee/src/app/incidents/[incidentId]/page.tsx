import Link from "next/link";

export default async function IncidentDetail(props : PageProps<"/incidents/[incidentId]">) {
    const params = await props.params;
    return(
        <main>
        <h1>통합 사건 상세</h1>
        <p>{params.incidentId}</p>
        <Link href="/">
            사건 목록
          </Link>
        </main>
    )
};