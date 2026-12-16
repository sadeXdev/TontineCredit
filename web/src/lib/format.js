export const fcfa = (n) => `${Number(n).toLocaleString('fr-FR')} FCFA`

export const FREQUENCY = { weekly: 'Chaque semaine', biweekly: 'Toutes les 2 semaines', monthly: 'Chaque mois' }

export const GROUP_STATUS = {
  pending: 'En préparation',
  active: 'Actif',
  suspended: 'Suspendu',
  closed: 'Fermé',
}

export const ROLE = { manager: 'Manager', treasurer: 'Trésorier', secretary: 'Secrétaire', member: 'Membre' }

// Labels for the factor codes the API sends
export const FACTOR = {
  payment_consistency: 'Ponctualité des paiements',
  post_pot_behavior: 'Comportement après la cagnotte',
  participation_duration: 'Durée de participation',
  group_quality: 'Qualité des groupes',
  multi_group: 'Plusieurs groupes',
  role_history: 'Historique de rôle',
}

// Cosmetic only: the colour of the score number. The label itself comes from the API.
export function scoreColor(score) {
  if (score >= 750) return 'text-green-600'
  if (score >= 670) return 'text-blue-600'
  if (score >= 580) return 'text-amber-600'
  return 'text-red-600'
}

export const CYCLE_STATUS = {
  upcoming: 'À venir',
  active: 'En cours',
  locked: 'Versement en cours',
  disputed: 'Litige',
  completed: 'Terminé',
}

export const dateFr = (iso) => new Date(`${iso}T00:00:00`).toLocaleDateString('fr-FR')

export const CONTRIBUTION_STATUS = {
  pending: 'En attente',
  partial: 'Partiel',
  on_time: 'À jour',
  late: 'En retard',
  missed: 'Manqué',
}

export const PAYOUT_STATUS = {
  awaiting_recipient: 'Attente du bénéficiaire',
  awaiting_quorum: 'Attente du quorum',
  completed: 'Distribué',
  disputed: 'Contesté',
  voided: 'Annulé',
}

export const SWAP_STATUS = {
  pending: 'En attente',
  approved: 'Approuvé',
  declined: 'Refusé',
  cancelled: 'Annulé',
}

export const VOTE_STATUS = {
  open: 'En cours',
  approved: 'Approuvé',
  rejected: 'Rejeté',
  cancelled: 'Annulé',
  expired: 'Expiré',
}