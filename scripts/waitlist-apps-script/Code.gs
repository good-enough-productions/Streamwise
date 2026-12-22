/**
 * StreamWise Early-Access Waitlist Web App (Google Apps Script, $0/mo).
 * Appends [timestamp, email, source, user_agent_short] to "StreamWise Waitlist".
 * Uses a honeypot field ("website") to quietly drop spam bots.
 */

const SHEET_NAME = 'StreamWise Waitlist';

function getOrCreateSheet_() {
  const props = PropertiesService.getScriptProperties();
  let sheetId = props.getProperty('SHEET_ID');
  let ss = null;
  if (sheetId) {
    try {
      ss = SpreadsheetApp.openById(sheetId);
    } catch (e) {
      ss = null;
    }
  }
  if (!ss) {
    ss = SpreadsheetApp.create(SHEET_NAME);
    props.setProperty('SHEET_ID', ss.getId());
    const sh = ss.getSheets()[0];
    sh.setName('Signups');
    sh.appendRow(['timestamp', 'email', 'source', 'user_agent']);
  }
  let sh = ss.getSheetByName('Signups');
  if (!sh) {
    sh = ss.getSheets()[0];
    if (sh.getLastRow() === 0) {
      sh.appendRow(['timestamp', 'email', 'source', 'user_agent']);
    }
  }
  return { ss, sh };
}

function jsonReply_(obj) {
  return ContentService
    .createTextOutput(JSON.stringify(obj))
    .setMimeType(ContentService.MimeType.JSON);
}

function doGet() {
  const { sh } = getOrCreateSheet_();
  const count = Math.max(0, sh.getLastRow() - 1);
  return jsonReply_({ ok: true, count });
}

function doPost(e) {
  try {
    let payload = {};
    if (e && e.postData && e.postData.contents) {
      try {
        payload = JSON.parse(e.postData.contents);
      } catch (err) {
        payload = e.parameter || {};
      }
    } else if (e && e.parameter) {
      payload = e.parameter;
    }

    // Honeypot: pretend success so bots move on without polluting the Sheet.
    if (payload.website && String(payload.website).trim() !== '') {
      return jsonReply_({ ok: true, ignored: true });
    }

    const email = String(payload.email || '').trim().toLowerCase();
    const emailOk = /^[^\s@]+@[^\s@]+\.[^\s@]{2,}$/.test(email) && email.length <= 254;
    if (!emailOk) {
      return jsonReply_({ ok: false, error: 'Please enter a valid email address.' });
    }

    const source = String(payload.source || 'dannyschmidgall.com').slice(0, 80);
    const ua = String(payload.ua || '').slice(0, 120);
    const ts = new Date().toISOString();

    const { sh } = getOrCreateSheet_();
    sh.appendRow([ts, email, source, ua]);
    return jsonReply_({ ok: true });
  } catch (err) {
    return jsonReply_({ ok: false, error: 'Could not save signup right now.' });
  }
}
