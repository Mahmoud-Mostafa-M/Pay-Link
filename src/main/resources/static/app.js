let userId = null;

async function api(path, options = {}) {
  const response = await fetch(path, options);
  const text = await response.text();
  let body = null;
  try { body = text ? JSON.parse(text) : null; } catch { body = text; }
  if (!response.ok) throw new Error(body?.error || body?.message || JSON.stringify(body));
  return body;
}

function jsonHeaders() { return { 'Content-Type': 'application/json' }; }
function show(id, value, type = '') {
  const element = document.getElementById(id);
  element.className = 'result ' + type;
  element.textContent = typeof value === 'string' ? value : JSON.stringify(value, null, 2);
}

async function setup() {
  const billers = [
    ['ELECTRO','ElectroCo','ELECTRICITY','meterNumber','Meter number','FIXED','0.00'],
    ['AQUACO','AquaCo','WATER','accountNumber','Account number','FIXED','0.00'],
    ['TOPUPNET','TopUpNet','MOBILE','phoneNumber','Phone number','PERCENT','1.00']
  ];
  const created = [];
  for (const [code,name,service,field,label,fee,minFee] of billers) {
    try {
      created.push(await api('/api/admin/billers', { method:'POST', headers:jsonHeaders(), body:JSON.stringify({code,name,active:true,services:[{serviceCode:service,feeType:fee,minFee,minAmount:'5.00',maxAmount:'10000.00',fields:[{fieldName:field,label,required:true}]}]}) }));
    } catch (error) {
      if (!String(error).includes('already exists')) throw error;
      created.push({code, status:'already configured'});
    }
  }
  show('payment', created, 'success');
}

async function register() {
  const body = { name:document.getElementById('name').value.trim(), phone:document.getElementById('phone').value.trim(), role:'CUSTOMER' };
  const account = await api('/api/accounts', { method:'POST', headers:jsonHeaders(), body:JSON.stringify(body) });
  userId = account.id;
  show('account', account, 'success');
  await wallet();
}

async function wallet() {
  if (!userId) throw new Error('Register an account first');
  return show('wallet', await api(`/api/accounts/${userId}/wallet`), 'success');
}

async function topup() {
  if (!userId) throw new Error('Register an account first');
  const amount = document.getElementById('topupAmount').value;
  show('wallet', await api(`/api/accounts/${userId}/topup`, {method:'POST',headers:jsonHeaders(),body:JSON.stringify({amount,method:'AGENT_CASH',agentId:null})}), 'success');
}

async function pay() {
  if (!userId) throw new Error('Register an account first');
  const code = document.getElementById('biller').value;
  const accountRef = document.getElementById('accountRef').value.trim();
  const amount = document.getElementById('billAmount').value.trim();
  const serviceCode = code === 'ELECTRO' ? 'ELECTRICITY' : code === 'AQUACO' ? 'WATER' : 'MOBILE';
  if (!accountRef) throw new Error('Enter an account reference');

  const inquiry = await api('/api/payments/inquire', {method:'POST',headers:jsonHeaders(),body:JSON.stringify({billerCode:code,serviceCode,accountRef,amount:amount || null})});
  if (!inquiry.success) throw new Error(inquiry.errorMessage || 'Bill inquiry failed');

  const payment = await api('/api/payments', {method:'POST',headers:{...jsonHeaders(),'Idempotency-Key':'web-'+crypto.randomUUID()},body:JSON.stringify({userId,agentId:null,billerCode:code,serviceCode,accountRef,billNumber:inquiry.billNumber,amount:inquiry.billAmount})});
  const confirmed = await api(`/api/payments/${payment.reference}/confirm`, {method:'POST'});
  show('payment', {inquiry, payment:confirmed}, confirmed.state === 'REFUNDED' || confirmed.state === 'FAILED' ? 'error' : 'success');
  await wallet();
  await refresh();
}

async function refresh() {
  if (!userId) return;
  const payments = await api(`/api/accounts/${userId}/payments?size=50`);
  const tbody = document.getElementById('history');
  if (!payments.length) { tbody.innerHTML='<tr><td colspan="5">No payments</td></tr>'; return; }
  tbody.innerHTML = payments.map(p=>`<tr><td>${p.reference}</td><td>${p.billerCode}</td><td>${p.totalAmount}</td><td><span class="badge ${p.state}">${p.state}</span></td><td>${p.failureReason || '—'}</td></tr>`).join('');
}

async function health() {
  try { const h=await api('/api/health'); const el=document.getElementById('health'); el.textContent=h.status || 'UP'; el.className='health'; }
  catch { const el=document.getElementById('health'); el.textContent='Backend offline'; el.className='health down'; }
}

for (const [id,fn] of [['setup',setup],['register',register],['topup',topup],['pay',pay],['refresh',refresh]]) {
  document.getElementById(id).addEventListener('click', async () => { try { await fn(); } catch(e) { show(id==='pay'?'payment':'account', e.message, 'error'); } });
}
document.getElementById('biller').addEventListener('change', e => {
  document.getElementById('accountRef').value = e.target.value === 'ELECTRO' ? 'MTR-1001' : e.target.value === 'AQUACO' ? 'WATER-1001' : '01000000001';
});
health();
