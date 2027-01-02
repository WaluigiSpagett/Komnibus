export async function testSelfHostedConnection(baseUrl: string, authHeader?: string): Promise<boolean> {
  try {
    const resp = await fetch(baseUrl, {
      method: 'GET',
      headers: authHeader ? { Authorization: authHeader } : undefined,
    });
    return resp.status >= 200 && resp.status < 400;
  } catch {
    return false;
  }
}
