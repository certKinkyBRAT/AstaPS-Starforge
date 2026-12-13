(() => {
  'use strict';
  const el = id => document.getElementById(id);
  const prices = [...document.querySelectorAll('.price[data-key=chorus]')];
  const pretty = n => n.toLocaleString('en-US');
  const names = {chorus: 'Gnostic Chorus'};
  const modal = el('confirm');
  let token = '', state, pending, busy = false, uncertain = false;
  const notice = text => { el('notice').textContent = text; };

  function render() {
    el('status').textContent = state ? 'Linked' : 'Guest';
    el('pair').hidden = !!state;
    el('leave').hidden = el('account').hidden = !state;
    if (state) {
      el('uid').textContent = 'UID ' + state.uid;
      el('level').textContent = 'BP Level ' + state.level;
      el('funds').textContent = pretty(state.balance);
    }
    for (const button of prices) {
      const key = button.dataset.key;
      const price = state ? state[key] : 5000;
      const label = price ? pretty(price) + ' Primogems'
        : 'Owned';
      button.querySelector('span').textContent = label;
      button.setAttribute('aria-label', names[key] + ', ' + label);
      button.disabled = !price || uncertain || busy;
    }
    for (const button of document.querySelectorAll('button:not(.price)')) button.disabled = busy;
  }

  function reset() {
    state = pending = null;
    token = el('code').value = '';
    uncertain = false;
    modal.close();
  }

  async function send(action, key = token) {
    if (busy) return;
    busy = true;
    render();
    const purchase = action.startsWith('BUY ');
    const controller = new AbortController();
    const timer = setTimeout(() => controller.abort(), 12000);
    notice(purchase ? 'Checking purchase…' : 'Connecting…');
    try {
      const response = await fetch('/bp/session', {
        method:'POST', credentials:'omit', cache:'no-store', redirect:'error',
        headers:{'X-Pass-Key':key, 'X-Pass-Action':action}, signal:controller.signal
      });
      if (!response.ok && response.status !== 401) throw Error();
      const data = await response.json();
      if (data.status === 'EXPIRED' || data.status === 'OFFLINE') {
        reset();
        notice(action === 'LINK' ? 'Invalid or expired code. Stay online and send /gnostic for a new one.'
          : 'Link expired. Stay online and get a new code with /gnostic.');
        return;
      }
      if (data.status === 'DISCONNECTED') {
        reset();
        notice('Disconnected.');
        return;
      }
      if (!data.state || !Number.isInteger(data.state.balance)) throw Error();
      if (action === 'LINK') {
        if (!data.token) throw Error();
        token = data.token;
        el('code').value = '';
      }
      state = data.state;
      uncertain = false;
      switch (data.status) {
        case 'SUCCESS': notice(names[action.split(' ')[1].toLowerCase()] + ' unlocked.'); break;
        case 'FUNDS': notice('You need more Primogems for this pass.'); break;
        case 'STALE': notice('Your pass changed. Review the updated cards before buying.'); break;
        case 'DECLINED': notice('Purchase declined. Check inventory space and balance in game.'); break;
        case 'LINKED': case 'OK': notice(''); break;
        default: throw Error();
      }
    } catch {
      if (action === 'DISCONNECT') {
        reset();
        notice('This tab is unlinked. Send /gnostic in game to revoke any previous code.');
      } else if (purchase || uncertain) {
        uncertain = true;
        notice('Purchase result unknown. Tap Refresh or check your pass in game before trying again.');
      } else {
        notice('Could not reach the server. Check your connection and try again.');
      }
    } finally {
      clearTimeout(timer);
      busy = false;
      render();
    }
  }

  el('link').onsubmit = event => {
    event.preventDefault();
    const key = el('code').value.toUpperCase().replace(/[\s-]/g, '');
    if (!/^[A-HJ-NP-Z2-9]{10}$/.test(key)) return notice('Enter the 10 characters from your game chat.');
    send('LINK', key);
  };
  el('leave').onclick = () => send('DISCONNECT');
  el('refresh').onclick = () => send('STATE');

  for (const button of prices) button.onclick = () => {
    if (!state) {
      notice('Link your account first. You will confirm the price before paying.');
      el('code').focus();
      return;
    }
    const key = button.dataset.key;
    const cost = state[key];
    if (!cost || busy || uncertain) return;
    if (state.balance < cost) {
      notice('You need ' + pretty(cost - state.balance) + ' more Primogems for ' + names[key] + '.');
      return;
    }
    pending = ['BUY', key.toUpperCase(), cost, state.period, state.level, state.hymn, state.chorus].join(' ');
    el('title').textContent = names[key];
    el('question').textContent = 'Spend ' + pretty(cost) + ' Primogems on UID ' + state.uid
      + ' for this period? You’ll have ' + pretty(state.balance - cost) + ' left.';
    el('details').textContent = 'Gnostic Hymn is already active. Your BP level will be '
      + Math.min(50, state.level + 10) + '.';
    el('pay').textContent = 'Pay ' + pretty(cost);
    modal.showModal();
  };
  el('cancel').onclick = () => modal.close();
  modal.onclose = () => { pending = null; };
  el('pay').onclick = () => {
    if (!pending || busy) return;
    const order = pending;
    pending = null;
    modal.close();
    send(order);
  };
  render();
})();
